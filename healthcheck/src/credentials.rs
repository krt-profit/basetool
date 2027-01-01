//! Reads the mounted JDK stores afresh for each probe.

use std::env;
use std::fs::File;
use std::path::Path;
use zeroize::Zeroizing;

use crate::Result;
use crate::failure::Failure;
use crate::store::{self, Identity};

const MAX_STORE_BYTES: usize = 64 * 1024;

fn location(value: &str) -> Result<&Path> {
    let path = match value.strip_prefix("file://") {
        Some(path) if path.starts_with('/') => path,
        Some(_) => return Err(Failure::Config),
        None => value.strip_prefix("file:").unwrap_or(value),
    };
    if path.trim().is_empty() || path.starts_with("//") || path.contains([':', '?', '#', '\0']) {
        return Err(Failure::Config);
    }
    Ok(Path::new(path))
}

fn read(value: &str) -> Result<Zeroizing<Vec<u8>>> {
    use std::io::Read;

    let input = File::open(location(value)?).map_err(|_| Failure::Credentials)?;
    if !input
        .metadata()
        .map_err(|_| Failure::Credentials)?
        .is_file()
    {
        return Err(Failure::Credentials);
    }
    let mut buffer = Zeroizing::new(Vec::with_capacity(MAX_STORE_BYTES + 1));
    input
        .take((MAX_STORE_BYTES + 1) as u64)
        .read_to_end(&mut buffer)
        .map_err(|_| Failure::Credentials)?;
    if buffer.is_empty() || buffer.len() > MAX_STORE_BYTES {
        return Err(Failure::Credentials);
    }
    Ok(buffer)
}

pub(crate) fn load() -> Result<Identity> {
    let service = read(&env::var("SERVER_SSL_KEY_STORE").map_err(|_| Failure::Config)?)?;
    let trust = read(&env::var("INTERNAL_TLS_TRUSTSTORE").map_err(|_| Failure::Config)?)?;
    let password =
        Zeroizing::new(env::var("SERVER_SSL_KEY_STORE_PASSWORD").map_err(|_| Failure::Config)?);
    let trust_password =
        Zeroizing::new(env::var("INTERNAL_TLS_TRUSTSTORE_PASSWORD").map_err(|_| Failure::Config)?);
    store::decode(&service, &password, &trust, &trust_password)
}

#[cfg(test)]
mod tests {
    use std::path::Path;

    use super::location;
    use crate::failure::Failure;

    #[test]
    fn only_plain_locations_and_local_file_resources_are_accepted() {
        for value in [
            "/run/secrets/service.p12",
            "file:/run/secrets/service.p12",
            "file:///run/secrets/service.p12",
        ] {
            assert_eq!(
                location(value).expect("mounted file"),
                Path::new("/run/secrets/service.p12")
            );
        }
        for value in [
            "",
            "   ",
            "file:",
            "classpath:service.p12",
            "file://host/key",
            "https://host",
            "file:/key?x",
        ] {
            assert_eq!(location(value), Err(Failure::Config));
        }
    }
}
