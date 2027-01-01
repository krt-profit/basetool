//! The probe discloses only the failed stage, never inputs or peer data.

use std::io::{self, Write};

use crate::Result;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub(crate) enum Failure {
    Config,
    Credentials,
    Connect,
    ConnectTimeout,
    Tls,
    TlsTimeout,
    Http2,
    Http2Timeout,
    Status,
    TotalTimeout,
    Internal,
}

impl Failure {
    fn line(self) -> &'static [u8] {
        match self {
            Self::Config => b"config\n",
            Self::Credentials => b"credentials\n",
            Self::Connect => b"connect\n",
            Self::ConnectTimeout => b"connect_timeout\n",
            Self::Tls => b"tls\n",
            Self::TlsTimeout => b"tls_timeout\n",
            Self::Http2 => b"http2\n",
            Self::Http2Timeout => b"http2_timeout\n",
            Self::Status => b"status\n",
            Self::TotalTimeout => b"total_timeout\n",
            Self::Internal => b"internal\n",
        }
    }
}

pub(crate) fn report(outcome: Result<()>, mut stderr: impl Write) -> io::Result<()> {
    if let Err(failure) = outcome {
        stderr.write_all(failure.line())?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::Failure;

    #[test]
    fn only_fixed_diagnostics_reach_stderr() {
        for (error, line) in [
            (Failure::Config, "config\n"),
            (Failure::Credentials, "credentials\n"),
            (Failure::Connect, "connect\n"),
            (Failure::ConnectTimeout, "connect_timeout\n"),
            (Failure::Tls, "tls\n"),
            (Failure::TlsTimeout, "tls_timeout\n"),
            (Failure::Http2, "http2\n"),
            (Failure::Http2Timeout, "http2_timeout\n"),
            (Failure::Status, "status\n"),
            (Failure::TotalTimeout, "total_timeout\n"),
            (Failure::Internal, "internal\n"),
        ] {
            let mut output = Vec::new();
            super::report(Err(error), &mut output).expect("capture diagnostic");
            assert_eq!(output, line.as_bytes());
        }
    }
}
