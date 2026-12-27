use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use libresoda::soda::signature::{
    HttpSignature, SignRequest, SignResponse, SignatureProvider,
};

const DEFAULT_SIGNER_URL: &str = "https://signer.lingchuanbio.com/sign";
const DEFAULT_SIGNER_TOKEN: &str = "b356ad402bc31ee9e5a99cfdbf41eaa39961a562251c3359";

const COMMUNITY_SIGNER_URL: &str = "https://signer.xxx91n.com/sign";
const COMMUNITY_SIGNER_TOKEN: &str = "79a91f8685c343e2cc6ade18ada6ccaadcd17578cf1cea59";

const SIGN_TIMEOUT_MS: u64 = 2500;
const CIRCUIT_COOLDOWN: Duration = Duration::from_secs(300);

#[derive(Default)]
struct SignerHealth {
    primary_cooldown_until: Option<Instant>,
    backup_cooldown_until: Option<Instant>,
    primary_latency_ms: u64,
    backup_latency_ms: u64,
}

impl SignerHealth {
    fn is_primary_healthy(&self, now: Instant) -> bool {
        self.primary_cooldown_until.map(|t| now >= t).unwrap_or(true)
    }

    fn is_backup_healthy(&self, now: Instant) -> bool {
        self.backup_cooldown_until.map(|t| now >= t).unwrap_or(true)
    }

    fn choose_order(&self, now: Instant) -> [bool; 2] {
        let p_ok = self.is_primary_healthy(now);
        let b_ok = self.is_backup_healthy(now);
        match (p_ok, b_ok) {
            (true, false) => [true, false],
            (false, true) => [false, true],
            (true, true) => {
                if self.backup_latency_ms > 0
                    && (self.primary_latency_ms == 0 || self.backup_latency_ms < self.primary_latency_ms)
                {
                    [false, true]
                } else {
                    [true, false]
                }
            }
            (false, false) => [true, false],
        }
    }
}

pub struct DualPublicSigner {
    primary: HttpSignature,
    backup: HttpSignature,
    health: Mutex<SignerHealth>,
}

impl DualPublicSigner {
    pub fn new() -> Self {
        let primary = HttpSignature::new(DEFAULT_SIGNER_URL)
            .with_token(DEFAULT_SIGNER_TOKEN)
            .timeout_ms(SIGN_TIMEOUT_MS)
            .retries(0);
        let backup = HttpSignature::new(COMMUNITY_SIGNER_URL)
            .with_token(COMMUNITY_SIGNER_TOKEN)
            .timeout_ms(SIGN_TIMEOUT_MS)
            .retries(0);
        Self {
            primary,
            backup,
            health: Mutex::new(SignerHealth::default()),
        }
    }

    fn try_node(&self, use_primary: bool, request: &SignRequest) -> libresoda::Result<SignResponse> {
        let started = Instant::now();
        let res = if use_primary {
            self.primary.sign(request)
        } else {
            self.backup.sign(request)
        };
        let elapsed = started.elapsed().as_millis() as u64;

        if let Ok(mut h) = self.health.lock() {
            match &res {
                Ok(resp) if !resp.is_empty() => {
                    if use_primary {
                        h.primary_cooldown_until = None;
                        h.primary_latency_ms = elapsed.max(1);
                    } else {
                        h.backup_cooldown_until = None;
                        h.backup_latency_ms = elapsed.max(1);
                    }
                }
                _ => {
                    let until = Instant::now() + CIRCUIT_COOLDOWN;
                    if use_primary {
                        h.primary_cooldown_until = Some(until);
                    } else {
                        h.backup_cooldown_until = Some(until);
                    }
                }
            }
        }
        res
    }
}

impl SignatureProvider for DualPublicSigner {
    fn sign(&self, request: &SignRequest) -> libresoda::Result<SignResponse> {
        let now = Instant::now();
        let (order, skip_second_if_cooling) = self
            .health
            .lock()
            .map(|h| {
                let ord = h.choose_order(now);
                let second_ok = if ord[1] {
                    h.is_primary_healthy(now)
                } else {
                    h.is_backup_healthy(now)
                };
                (ord, !second_ok)
            })
            .unwrap_or(([true, false], false));

        match self.try_node(order[0], request) {
            Ok(resp) if !resp.is_empty() => Ok(resp),
            first_res => {
                // 即使第二个节点在冷却期，当首选节点失败时仍做一次兜底探测
                let _ = skip_second_if_cooling;
                match self.try_node(order[1], request) {
                    Ok(resp) if !resp.is_empty() => Ok(resp),
                    _ => first_res,
                }
            }
        }
    }

    fn name(&self) -> &'static str {
        "qishui-watch-dual-circuit-signer"
    }
}

pub fn build_provider(mode: &str) -> Option<Arc<dyn SignatureProvider>> {
    match mode {
        "off" => None,
        "primary" => Some(Arc::new(
            HttpSignature::new(DEFAULT_SIGNER_URL)
                .with_token(DEFAULT_SIGNER_TOKEN)
                .timeout_ms(3000)
                .retries(0),
        )),
        "community" => Some(Arc::new(
            HttpSignature::new(COMMUNITY_SIGNER_URL)
                .with_token(COMMUNITY_SIGNER_TOKEN)
                .timeout_ms(3000)
                .retries(0),
        )),
        _ => Some(Arc::new(DualPublicSigner::new())),
    }
}
