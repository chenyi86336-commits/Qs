use std::sync::Arc;

use libresoda::soda::signature::{
    HttpSignature, SignRequest, SignResponse, SignatureProvider,
};

// 内置默认公共签名节点（零服务器开箱即用，token 严禁输出到日志或界面）
const DEFAULT_SIGNER_URL: &str = "https://signer.lingchuanbio.com/sign";
const DEFAULT_SIGNER_TOKEN: &str = "b356ad402bc31ee9e5a99cfdbf41eaa39961a562251c3359";

// 内置社区备用公共签名节点（主节点波动时自动故障切换）
const COMMUNITY_SIGNER_URL: &str = "https://signer.xxx91n.com/sign";
const COMMUNITY_SIGNER_TOKEN: &str = "79a91f8685c343e2cc6ade18ada6ccaadcd17578cf1cea59";

pub struct DualPublicSigner {
    primary: HttpSignature,
    backup: HttpSignature,
}

impl DualPublicSigner {
    pub fn new() -> Self {
        let primary = HttpSignature::new(DEFAULT_SIGNER_URL)
            .with_token(DEFAULT_SIGNER_TOKEN)
            .timeout_ms(6500)
            .retries(1);
        let backup = HttpSignature::new(COMMUNITY_SIGNER_URL)
            .with_token(COMMUNITY_SIGNER_TOKEN)
            .timeout_ms(6500)
            .retries(1);
        Self { primary, backup }
    }
}

impl SignatureProvider for DualPublicSigner {
    fn sign(&self, request: &SignRequest) -> libresoda::Result<SignResponse> {
        match self.primary.sign(request) {
            Ok(resp) if !resp.is_empty() => Ok(resp),
            first_res => match self.backup.sign(request) {
                Ok(resp) if !resp.is_empty() => Ok(resp),
                _ => first_res,
            },
        }
    }

    fn name(&self) -> &'static str {
        "qishui-watch-dual-public-signer"
    }
}

pub fn build_provider(mode: &str) -> Option<Arc<dyn SignatureProvider>> {
    match mode {
        "off" => None,
        "primary" => Some(Arc::new(
            HttpSignature::new(DEFAULT_SIGNER_URL)
                .with_token(DEFAULT_SIGNER_TOKEN)
                .timeout_ms(7000)
                .retries(1),
        )),
        "community" => Some(Arc::new(
            HttpSignature::new(COMMUNITY_SIGNER_URL)
                .with_token(COMMUNITY_SIGNER_TOKEN)
                .timeout_ms(7000)
                .retries(1),
        )),
        _ => Some(Arc::new(DualPublicSigner::new())),
    }
}
