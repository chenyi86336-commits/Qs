use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LyricWordDto {
    pub start_ms: i64,
    pub duration_ms: i64,
    pub text: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LyricLineDto {
    pub time_ms: i64,
    pub duration_ms: i64,
    pub text: String,
    pub words: Vec<LyricWordDto>,
}

/// 统一解析：
/// 1. 汽水原始逐字歌词（`[start_ms,dur_ms]<offset,dur>字` 或 `[start_ms,dur_ms]字<offset,dur>`）
/// 2. 落雪逐字歌词 lxlyric（`[mm:ss.mmm]<offset_ms,dur_ms>字`）
/// 3. 标准 LRC 歌词（`[mm:ss.cc]歌词`）
pub fn parse_raw_or_lrc_lyrics(raw: &str) -> Vec<LyricLineDto> {
    let trimmed_all = raw.trim();
    if trimmed_all.is_empty() {
        return Vec::new();
    }
    let krc_lines = parse_word_level_lines(trimmed_all);
    if !krc_lines.is_empty() {
        return finalize_durations(krc_lines);
    }
    let lrc_lines = parse_lrc_lines(trimmed_all);
    finalize_durations(lrc_lines)
}

fn parse_word_level_lines(raw: &str) -> Vec<LyricLineDto> {
    let mut result: Vec<LyricLineDto> = Vec::new();
    for raw_line in raw.lines() {
        let line = raw_line.trim();
        if !line.starts_with('[') {
            continue;
        }
        let Some(close_idx) = line.find(']') else {
            continue;
        };
        let header = &line[1..close_idx];
        let Some((start_str, dur_str)) = header.split_once(',') else {
            continue;
        };
        let Ok(line_start) = start_str.trim().parse::<i64>() else {
            continue;
        };
        let Ok(line_dur) = dur_str.trim().parse::<i64>() else {
            continue;
        };
        let body = &line[close_idx + 1..];
        if body.trim().is_empty() {
            continue;
        }
        let words = extract_words_from_body(body, line_start);
        let full_text: String = if !words.is_empty() {
            words.iter().map(|w| w.text.as_str()).collect()
        } else {
            strip_angle_tags(body).trim().to_string()
        };
        let clean_text = full_text.trim().to_string();
        if clean_text.is_empty() {
            continue;
        }
        result.push(LyricLineDto {
            time_ms: line_start.max(0),
            duration_ms: line_dur.max(0),
            text: clean_text,
            words,
        });
    }
    result.sort_by_key(|item| item.time_ms);
    result
}

fn extract_words_from_body(body: &str, line_start_ms: i64) -> Vec<LyricWordDto> {
    if !body.contains('<') || !body.contains('>') {
        return Vec::new();
    }
    let starts_with_tag = body.trim_start().starts_with('<');
    let mut words: Vec<LyricWordDto> = Vec::new();
    if starts_with_tag {
        let mut rest = body;
        while let Some(open) = rest.find('<') {
            let after_open = &rest[open + 1..];
            let Some(close) = after_open.find('>') else {
                break;
            };
            let tag_content = &after_open[..close];
            rest = &after_open[close + 1..];
            let next_open = rest.find('<').unwrap_or(rest.len());
            let word_text = &rest[..next_open];
            rest = &rest[next_open..];
            if word_text.is_empty() {
                continue;
            }
            if let Some((start_ms, dur_ms)) = parse_word_tag(tag_content, line_start_ms) {
                words.push(LyricWordDto {
                    start_ms,
                    duration_ms: dur_ms,
                    text: word_text.to_string(),
                });
            }
        }
    } else {
        let mut rest = body;
        while !rest.is_empty() {
            let Some(open) = rest.find('<') else {
                let tail = rest.trim();
                if !tail.is_empty() {
                    let fallback_start = words
                        .last()
                        .map(|w| w.start_ms + w.duration_ms)
                        .unwrap_or(line_start_ms);
                    words.push(LyricWordDto {
                        start_ms: fallback_start,
                        duration_ms: 300,
                        text: tail.to_string(),
                    });
                }
                break;
            };
            let word_text = &rest[..open];
            let after_open = &rest[open + 1..];
            let Some(close) = after_open.find('>') else {
                break;
            };
            let tag_content = &after_open[..close];
            rest = &after_open[close + 1..];
            if word_text.is_empty() {
                continue;
            }
            if let Some((start_ms, dur_ms)) = parse_word_tag(tag_content, line_start_ms) {
                words.push(LyricWordDto {
                    start_ms,
                    duration_ms: dur_ms,
                    text: word_text.to_string(),
                });
            }
        }
    }
    words
}

fn parse_word_tag(tag: &str, line_start_ms: i64) -> Option<(i64, i64)> {
    let mut parts = tag.split(',');
    let first: i64 = parts.next()?.trim().parse().ok()?;
    let second: i64 = parts.next()?.trim().parse().ok()?;
    let start_ms = if line_start_ms > 0 && first < line_start_ms {
        line_start_ms.saturating_add(first)
    } else {
        first.max(0)
    };
    Some((start_ms, second.max(40)))
}

fn strip_angle_tags(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut inside = false;
    for ch in input.chars() {
        if ch == '<' {
            inside = true;
        } else if ch == '>' {
            inside = false;
        } else if !inside {
            out.push(ch);
        }
    }
    out
}

pub fn parse_lrc_lines(raw_lrc: &str) -> Vec<LyricLineDto> {
    let mut lines: Vec<LyricLineDto> = Vec::new();
    let mut offset_ms: i64 = 0;

    for raw_line in raw_lrc.lines() {
        let trimmed = raw_line.trim();
        if trimmed.is_empty() {
            continue;
        }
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

        let has_lx_words = cursor.contains('<') && cursor.contains('>');
        for ts in timestamps {
            let adjusted = (ts - offset_ms).max(0);
            let words = if has_lx_words {
                extract_words_from_body(cursor, adjusted)
            } else {
                Vec::new()
            };
            let text = if !words.is_empty() {
                words.iter().map(|w| w.text.as_str()).collect::<String>().trim().to_string()
            } else {
                strip_angle_tags(cursor).trim().to_string()
            };
            if text.is_empty() {
                continue;
            }
            let word_dur = words
                .last()
                .map(|w| (w.start_ms + w.duration_ms - adjusted).max(0))
                .unwrap_or(0);
            lines.push(LyricLineDto {
                time_ms: adjusted,
                duration_ms: word_dur,
                text,
                words,
            });
        }
    }

    lines.sort_by_key(|item| item.time_ms);
    lines
}

fn finalize_durations(mut lines: Vec<LyricLineDto>) -> Vec<LyricLineDto> {
    let count = lines.len();
    for i in 0..count {
        if lines[i].duration_ms <= 0 {
            let next_start = if i + 1 < count {
                lines[i + 1].time_ms
            } else {
                lines[i].time_ms + 4000
            };
            lines[i].duration_ms = (next_start - lines[i].time_ms).clamp(800, 12_000);
        }
    }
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
