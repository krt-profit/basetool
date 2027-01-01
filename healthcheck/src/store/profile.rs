//! Validates the JDK PKCS#12 envelope and its work factor before deriving any keys.

use std::num::NonZeroU32;

use aws_lc_rs::cipher::{
    AES_256, AES_256_KEY_LEN, AES_CBC_IV_LEN, DecryptionContext, PaddedBlockDecryptingKey,
    UnboundCipherKey,
};
use aws_lc_rs::pbkdf2;
use keystore_core::Password;
use keystore_pkcs12::{
    AesCipher, MacAlgorithm, MacHash, MacParams, PbeAlgorithm, PbeCipher, PbeScheme, Prf,
};
use yasna::{ASN1Error, ASN1ErrorKind, ASN1Result, BERReader, BERReaderSeq, Tag};
use zeroize::Zeroizing;

use crate::Result;
use crate::failure::Failure;

const DATA: &[u64] = &[1, 2, 840, 113549, 1, 7, 1];
const ENCRYPTED_DATA: &[u64] = &[1, 2, 840, 113549, 1, 7, 6];
const PFX_VERSION: u32 = 3;
const ENCRYPTED_DATA_VERSION: u32 = 0;
const SALT_LEN: usize = 20;

// Exactly three PBKDF2 calls and two MAC derivations across the two archives.
const JDK_ITERATIONS: u32 = 10_000;

/// Checks a required field in the DER profile.
pub(super) fn require(condition: bool) -> ASN1Result<()> {
    if condition {
        Ok(())
    } else {
        Err(ASN1Error::new(ASN1ErrorKind::Invalid))
    }
}

/// Reads a CMS data content or an explicitly tagged bag value.
pub(super) fn tagged_bytes(reader: BERReader<'_, '_>, oid: &[u64]) -> ASN1Result<Vec<u8>> {
    reader.read_sequence(|fields| {
        require(fields.next().read_oid()?.components() == oid)?;
        fields
            .next()
            .read_tagged(Tag::context(0), |value| value.read_bytes())
    })
}

/// The authenticated safe and its mandatory integrity proof.
pub(super) struct Envelope {
    pub(super) content: Vec<u8>,
    mac: MacParams,
}

impl Envelope {
    /// Requires a canonical SHA-256 MacData with the mint's iteration count.
    pub(super) fn parse(bytes: &[u8]) -> Result<Self> {
        yasna::parse_der(bytes, |reader| {
            reader.read_sequence(|fields| {
                require(fields.next().read_u32()? == PFX_VERSION)?;
                let content = tagged_bytes(fields.next(), DATA)?;
                let der = fields.next().read_der()?;
                let mac =
                    MacParams::parse(&der).map_err(|_| ASN1Error::new(ASN1ErrorKind::Invalid))?;
                require(
                    mac.algorithm == MacAlgorithm::PbeHmac(MacHash::Sha256)
                        && mac.digest.len() == MacHash::Sha256.digest_len()
                        && mac.salt.len() == SALT_LEN
                        && mac.iterations == JDK_ITERATIONS
                        && mac.encode() == der,
                )?;
                Ok(Self { content, mac })
            })
        })
        .map_err(|_| Failure::Credentials)
    }

    /// Authenticates the exact bytes used for preflight.
    pub(super) fn verify(&self, password: &Password) -> Result<()> {
        if self
            .mac
            .verify(password, &self.content)
            .map_err(|_| Failure::Credentials)?
        {
            Ok(())
        } else {
            Err(Failure::Credentials)
        }
    }
}

/// Ciphertext with a validated PBES2 scheme.
pub(super) struct Encrypted {
    scheme: PbeScheme,
    ciphertext: Vec<u8>,
}

impl Encrypted {
    fn parse(algorithm: &[u8], ciphertext: Vec<u8>) -> ASN1Result<Self> {
        let scheme = PbeScheme::parse_algorithm_identifier(algorithm)
            .map_err(|_| ASN1Error::new(ASN1ErrorKind::Invalid))?;
        let expected = PbeAlgorithm::Pbes2 {
            cipher: PbeCipher::Aes(AesCipher::Aes256),
            prf: Some(Prf::HmacSha256),
        };
        require(
            scheme.algorithm == expected
                && scheme.key_length == Some(AES_256_KEY_LEN)
                && scheme.iterations == JDK_ITERATIONS
                && scheme.salt.len() == SALT_LEN
                && scheme.iv.len() == AES_CBC_IV_LEN
                && scheme.encode_algorithm_identifier() == algorithm
                && !ciphertext.is_empty()
                && ciphertext.len().is_multiple_of(AES_256.block_len()),
        )?;
        Ok(Self { scheme, ciphertext })
    }

    /// Reads an EncryptedPrivateKeyInfo.
    pub(super) fn key(reader: BERReader<'_, '_>) -> ASN1Result<Self> {
        reader.read_sequence(|fields| {
            Self::parse(&fields.next().read_der()?, fields.next().read_bytes()?)
        })
    }

    /// Reads the single encrypted certificate safe.
    pub(super) fn certificates(reader: BERReader<'_, '_>) -> ASN1Result<Self> {
        reader.read_sequence(|fields| {
            require(fields.next().read_oid()?.components() == ENCRYPTED_DATA)?;
            fields.next().read_tagged(Tag::context(0), |value| {
                value.read_sequence(|encrypted| {
                    require(encrypted.next().read_u32()? == ENCRYPTED_DATA_VERSION)?;
                    encrypted.next().read_sequence(Self::encrypted_content)
                })
            })
        })
    }

    fn encrypted_content(fields: &mut BERReaderSeq<'_, '_>) -> ASN1Result<Self> {
        require(fields.next().read_oid()?.components() == DATA)?;
        let algorithm = fields.next().read_der()?;
        let ciphertext = fields
            .next()
            .read_tagged_implicit(Tag::context(0), |value| value.read_bytes())?;
        Self::parse(&algorithm, ciphertext)
    }

    /// Decrypts the authenticated safe in place, keeping a single clearing plaintext buffer.
    pub(super) fn decrypt(self, password: &str) -> Result<Zeroizing<Vec<u8>>> {
        let iterations = NonZeroU32::new(self.scheme.iterations).ok_or(Failure::Credentials)?;
        let mut key = Zeroizing::new([0_u8; AES_256_KEY_LEN]);
        pbkdf2::derive(
            pbkdf2::PBKDF2_HMAC_SHA256,
            iterations,
            &self.scheme.salt,
            password.as_bytes(),
            key.as_mut_slice(),
        );
        let cipher_key =
            UnboundCipherKey::new(&AES_256, key.as_slice()).map_err(|_| Failure::Credentials)?;
        let cipher =
            PaddedBlockDecryptingKey::cbc_pkcs7(cipher_key).map_err(|_| Failure::Credentials)?;
        let iv: [u8; AES_CBC_IV_LEN] = self
            .scheme
            .iv
            .as_slice()
            .try_into()
            .map_err(|_| Failure::Credentials)?;
        let mut bytes = Zeroizing::new(self.ciphertext);
        let len = cipher
            .decrypt(&mut bytes, DecryptionContext::Iv128(iv.into()))
            .map_err(|_| Failure::Credentials)?
            .len();
        bytes.truncate(len);
        Ok(bytes)
    }
}

/// Reads the data wrapper of the private key safe.
pub(super) fn key_safe(reader: BERReader<'_, '_>) -> ASN1Result<Vec<u8>> {
    tagged_bytes(reader, DATA)
}
