use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LyricLineDto {
    pub time_ms: i64,
    pub text: String,
}

/// 解析标准 LRC 文本（兼容 `[mm:ss.cc]`、`[mm:ss.ccc]`、`[mm:ss]` 以及同行多时间戳），
/// 自动过滤元信息标签并按时间戳升序排列。
pub fn parse_lrc_lines(raw_lrc: &str) -> Vec<LyricLineDto> {
    let mut lines: Vec<LyricLineDto> = Vec::new();
    let mut offset_ms: i64 = 0;

    for raw_line in raw_lrc.lines() {
        let trimmed = raw_line.trim();
        if trimmed.is_empty() {
            continue;
        }

        // 解析全局偏移标签 [offset:xxx]
        if let Some(rest) = trimmed.strip_prefix("[offset:") {
            if let Some(val_str) = rest.strip_suffix(']') {
                if let Ok(parsed) = val_str.trim().parse::<i64>() {
                    offset_ms = parsed;
                }
            }
            continue;
        }

        let mut timestamps: Vec<i64> = Vec::new();
        let mut cursor = trimmed;

        while cursor.starts_with('[') {
            if let Some(close_idx) = cursor.find(']') {
                let tag = &cursor[1..close_idx];
                if let Some(ms) = parse_timestamp_ms(tag) {
                    timestamps.push(ms);
                    cursor = &cursor[close_idx + 1..];
                    continue;
                }
            }
            break;
        }

        if timestamps.is_empty() {
            continue;
        }

        let text = cursor.trim();
        if text.is_empty() {
            continue;
        }

        for ts in timestamps {
            let adjusted = (ts - offset_ms).max(0);
            lines.push(LyricLineDto {
                time_ms: adjusted,
                text: text.to_string(),
            });
        }
    }

    lines.sort_by_key(|item| item.time_ms);
    lines
}

fn parse_timestamp_ms(tag: &str) -> Option<i64> {
    let (min_part, sec_part) = tag.split_once(':')?;
    let mins: i64 = min_part.trim().parse().ok()?;
    if mins < 0 {
        return None;
    }

    let (secs, millis) = if let Some((s, frac)) = sec_part.split_once('.') {
        let s_val: i64 = s.trim().parse().ok()?;
        let frac_trimmed = frac.trim();
        let ms_val: i64 = match frac_trimmed.len() {
            0 => 0,
            1 => frac_trimmed.parse::<i64>().ok()? * 100,
            2 => frac_trimmed.parse::<i64>().ok()? * 10,
            _ => frac_trimmed[..3].parse::<i64>().ok()?,
        };
        (s_val, ms_val)
    } else {
        (sec_part.trim().parse::<i64>().ok()?, 0)
    };

    if !(0..60).contains(&secs) {
        return None;
    }

    Some(mins * 60_000 + secs * 1_000 + millis)
}
