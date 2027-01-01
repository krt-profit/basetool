//! Fixed management endpoints. No caller-supplied host reaches DNS, TLS or HTTP.

use std::ffi::OsString;

use crate::Result;
use crate::failure::Failure;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub(crate) enum Service {
    Backend,
    Frontend,
    Ingest,
}

impl Service {
    pub(crate) const ALL: [Self; 3] = [Self::Backend, Self::Frontend, Self::Ingest];

    pub(crate) fn from_args(mut args: impl Iterator<Item = OsString>) -> Result<Self> {
        let url = args.next().ok_or(Failure::Config)?;
        if args.next().is_some() {
            return Err(Failure::Config);
        }
        Self::ALL
            .into_iter()
            .find(|service| url == service.url().as_str())
            .ok_or(Failure::Config)
    }

    pub(crate) fn name(self) -> &'static str {
        match self {
            Self::Backend => "backend",
            Self::Frontend => "frontend",
            Self::Ingest => "ingest",
        }
    }

    pub(crate) fn port(self) -> u16 {
        match self {
            Self::Backend => 11271,
            Self::Frontend => 18091,
            Self::Ingest => 11272,
        }
    }

    pub(crate) fn url(self) -> String {
        format!(
            "https://localhost:{}/actuator/health/readiness",
            self.port()
        )
    }
}
