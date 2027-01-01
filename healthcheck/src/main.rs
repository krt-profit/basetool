//! One-shot mutual TLS readiness probe for the three application management ports.
#![forbid(unsafe_code)]

mod certificates;
mod client;
mod credentials;
mod failure;
mod observed_key;
mod peer;
mod service;
mod store;

#[cfg(test)]
mod tests;

use std::env;
use std::io;
use std::panic;
use std::process;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, RecvTimeoutError};
use std::thread;
use std::time::Duration;
use tokio::runtime::Builder;

use failure::Failure;
use service::Service;

type Result<T> = std::result::Result<T, Failure>;
const TOTAL_BUDGET: Duration = Duration::from_secs(4);

fn probe() -> Result<()> {
    let service = Service::from_args(env::args_os().skip(1))?;
    let identity = credentials::load()?;
    let runtime = Builder::new_current_thread()
        .enable_all()
        .build()
        .map_err(|_| Failure::Internal)?;
    runtime.block_on(client::probe(service, identity))
}

/// A blocked diagnostic must not keep the watchdog from terminating the process.
fn finish(outcome: Result<()>) {
    static REPORTING: AtomicBool = AtomicBool::new(false);
    if outcome.is_err() && REPORTING.swap(true, Ordering::Relaxed) {
        process::exit(1);
    }
    if failure::report(outcome, io::stderr()).is_err() || outcome.is_err() {
        process::exit(1);
    }
}

fn main() {
    panic::set_hook(Box::new(|_| finish(Err(Failure::Internal))));
    let (finished, receiver) = mpsc::channel();
    // A separate clock also covers blocking file reads and synchronous key derivation.
    let Ok(watchdog) = thread::Builder::new().spawn(move || {
        if let Err(RecvTimeoutError::Timeout) = receiver.recv_timeout(TOTAL_BUDGET) {
            finish(Err(Failure::TotalTimeout));
        }
    }) else {
        return finish(Err(Failure::Internal));
    };
    finish(probe());
    if finished.send(()).is_err() || watchdog.join().is_err() {
        finish(Err(Failure::Internal));
    }
}
