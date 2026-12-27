use std::collections::HashSet;

use libresoda::model::{Playlist, Song};
use libresoda::soda::feed::{SceneEntry, SCENE_DISCOVERY_RADIO};
use libresoda::soda::media_ref::{media_played_array, MediaPlayed, MEDIA_TYPE_TRACK};
use libresoda::soda::playlist::fetch_playlist_detail_paged;
use libresoda::Soda;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

#[derive(Debug, Clone, Serialize)]
pub struct FeedSceneDto {
    pub block_title: String,
    pub entry_type: String,
    pub text: String,
    pub scene_mode_id: i64,
    pub sub_queue_type: String,
    pub cover_url: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(default)]
pub struct PlayedInput {
    pub media_id: String,
    pub duration_seconds: i64,
    pub played_ms: i64,
}

pub fn fetch_feed_scenes(soda: &Soda) -> Result<Vec<FeedSceneDto>, String> {
    let resp = soda
        .feed_mode()
        .map_err(|e| format!("拉取漫游场景失败: {e}"))?;
    let mut seen: HashSet<(i64, String)> = HashSet::new();
    let mut list: Vec<FeedSceneDto> = Vec::new();
    for s in resp.scenes() {
        let dto = map_scene(s);
        if dto.text.trim().is_empty() {
            continue;
        }
        let key = (dto.scene_mode_id, dto.sub_queue_type.clone());
        if seen.insert(key) {
            list.push(dto);
        }
    }
    Ok(list)
}

fn map_scene(s: SceneEntry) -> FeedSceneDto {
    FeedSceneDto {
        block_title: s.block_title,
        entry_type: s.entry_type,
        text: s.text,
        scene_mode_id: s.scene_mode_id,
        sub_queue_type: s.sub_queue_type,
        cover_url: s.cover_url,
    }
}

pub fn fetch_discover_radios(soda: &Soda) -> Result<Vec<Playlist>, String> {
    let resp = soda
        .discover_mix(SCENE_DISCOVERY_RADIO, 0, "", 16)
        .map_err(|e| format!("拉取精选电台失败: {e}"))?;

    let mut seen: HashSet<String> = HashSet::new();
    let mut playlists: Vec<Playlist> = Vec::new();

    for block in resp.inner_block {
        for res in block.resources {
            let pl = res.entity.playlist;
            let pid = pl.id.trim().to_string();
            if pid.is_empty() || !seen.insert(pid.clone()) {
                continue;
            }
            let title = pl.display_title().trim().to_string();
            playlists.push(Playlist {
                id: pid,
                name: if title.is_empty() {
                    String::from("汽水电台")
                } else {
                    title
                },
                cover: pl.cover_url(),
                track_count: pl.count_tracks,
                play_count: 0,
                creator: String::from("汽水精选电台"),
                description: pl.desc,
                source: String::from("soda"),
                link: String::new(),
                extra: Default::default(),
            });
        }
    }

    Ok(playlists)
}

pub fn fetch_roaming_songs(
    soda: &Soda,
    scene_mode_id: i64,
    sub_queue_type: &str,
    played_inputs: &[PlayedInput],
) -> Result<Vec<Song>, String> {
    let played_ids: HashSet<String> = played_inputs
        .iter()
        .map(|p| p.media_id.trim().to_string())
        .filter(|id| !id.is_empty())
        .collect();

    let played_vec: Vec<MediaPlayed> = played_inputs
        .iter()
        .filter(|p| !p.media_id.trim().is_empty())
        .map(|p| {
            MediaPlayed::played(
                p.media_id.trim(),
                MEDIA_TYPE_TRACK,
                p.duration_seconds.max(0),
                p.played_ms.max(0),
            )
        })
        .collect();

    let played_arr = media_played_array(&played_vec);

    let mut body_map = serde_json::Map::new();
    body_map.insert(String::from("count"), json!(12));
    body_map.insert(String::from("media_played"), played_arr.clone());
    if scene_mode_id > 0 {
        body_map.insert(String::from("scene_mode_id"), json!(scene_mode_id));
    }
    if !sub_queue_type.trim().is_empty() {
        body_map.insert(
            String::from("sub_queue_type"),
            json!(sub_queue_type.trim()),
        );
    }
    let body = Value::Object(body_map);

    let mut primary_err = String::new();
    match soda.fetch_feed_song_tab(&body) {
        Ok(val) => {
            let extracted = extract_songs_from_feed_json(&val, &played_ids);
            if !extracted.is_empty() {
                return Ok(extracted);
            }
        }
        Err(e) => primary_err = format!("{e}"),
    }

    if scene_mode_id > 0 || !sub_queue_type.trim().is_empty() {
        let radio_body = json!({
            "scene_mode_id": scene_mode_id,
            "sub_queue_type": sub_queue_type.trim(),
            "media_played": played_arr,
            "count": 12,
        });
        if let Ok(val) = soda.fetch_feed_radio_tracks_body(&radio_body) {
            let extracted = extract_songs_from_feed_json(&val, &played_ids);
            if !extracted.is_empty() {
                return Ok(extracted);
            }
        }
    }

    let fallback_playlists = fetch_discover_radios(soda)
        .ok()
        .filter(|list| !list.is_empty())
        .or_else(|| soda.get_recommend_playlists().ok())
        .unwrap_or_default();

    if !fallback_playlists.is_empty() {
        let pick_idx = played_ids.len() % fallback_playlists.len();
        for offset in 0..fallback_playlists.len().min(3) {
            let pl = &fallback_playlists[(pick_idx + offset) % fallback_playlists.len()];
            let songs_res = fetch_playlist_detail_paged(soda, &pl.id)
                .map(|(_, s)| s)
                .or_else(|_| soda.get_playlist_songs(&pl.id));
            if let Ok(list) = songs_res {
                let filtered: Vec<Song> = list
                    .into_iter()
                    .filter(|s| !s.id.trim().is_empty() && !played_ids.contains(s.id.trim()))
                    .take(15)
                    .collect();
                if !filtered.is_empty() {
                    return Ok(filtered);
                }
            }
        }
    }

    if primary_err.is_empty() {
        Err(String::from("暂时没有获取到新的漫游曲目，请稍后重试"))
    } else {
        Err(format!("拉取私人漫游失败: {primary_err}"))
    }
}

fn extract_songs_from_feed_json(root: &Value, exclude_ids: &HashSet<String>) -> Vec<Song> {
    let mut seen: HashSet<String> = HashSet::new();
    let mut songs: Vec<Song> = Vec::new();
    collect_tracks_recursive(root, exclude_ids, &mut seen, &mut songs, 0);
    songs
}

fn collect_tracks_recursive(
    node: &Value,
    exclude_ids: &HashSet<String>,
    seen: &mut HashSet<String>,
    out: &mut Vec<Song>,
    depth: usize,
) {
    if depth > 9 || out.len() >= 25 {
        return;
    }

    match node {
        Value::Array(arr) => {
            for item in arr {
                collect_tracks_recursive(item, exclude_ids, seen, out, depth + 1);
            }
        }
        Value::Object(map) => {
            if let Some(track_val) = map.get("track") {
                if let Some(song) = try_parse_track_obj(track_val) {
                    if !exclude_ids.contains(&song.id) && seen.insert(song.id.clone()) {
                        out.push(song);
                        return;
                    }
                }
            }
            if let Some(song) = try_parse_track_obj(node) {
                if !exclude_ids.contains(&song.id) && seen.insert(song.id.clone()) {
                    out.push(song);
                    return;
                }
            }
            for (_, v) in map {
                if v.is_object() || v.is_array() {
                    collect_tracks_recursive(v, exclude_ids, seen, out, depth + 1);
                }
            }
        }
        _ => {}
    }
}

fn try_parse_track_obj(val: &Value) -> Option<Song> {
    let obj = val.as_object()?;
    let id = read_id_str(obj.get("id").or_else(|| obj.get("track_id")))?;
    if id.len() < 5 {
        return None;
    }

    let name = obj
        .get("name")
        .or_else(|| obj.get("title"))
        .and_then(|v| v.as_str())
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())?
        .to_string();

    let has_music_meta = obj.contains_key("artists")
        || obj.contains_key("artist")
        || obj.contains_key("album")
        || obj.contains_key("duration");
    if !has_music_meta {
        return None;
    }

    let artist = extract_artist_names(obj);
    let album_obj = obj.get("album").and_then(|v| v.as_object());
    let album = album_obj
        .and_then(|a| a.get("name").or_else(|| a.get("title")))
        .and_then(|v| v.as_str())
        .unwrap_or_default()
        .to_string();

    let cover = extract_cover_url(obj)
        .or_else(|| album_obj.and_then(extract_cover_url))
        .unwrap_or_default();

    let duration = obj
        .get("duration")
        .and_then(|v| v.as_i64())
        .unwrap_or(0);

    let is_vip = obj
        .get("is_vip")
        .and_then(|v| v.as_bool())
        .or_else(|| obj.get("only_vip_playable").and_then(|v| v.as_bool()))
        .unwrap_or(false);

    Some(Song {
        id,
        name,
        artist: if artist.is_empty() {
            String::from("汽水推荐")
        } else {
            artist
        },
        album,
        duration,
        cover,
        is_vip,
        source: String::from("soda"),
        ..Default::default()
    })
}

fn read_id_str(v: Option<&Value>) -> Option<String> {
    let val = v?;
    match val {
        Value::String(s) => {
            let t = s.trim();
            if t.is_empty() {
                None
            } else {
                Some(t.to_string())
            }
        }
        Value::Number(n) => Some(n.to_string()),
        _ => None,
    }
}

fn extract_artist_names(obj: &serde_json::Map<String, Value>) -> String {
    if let Some(arr) = obj.get("artists").and_then(|v| v.as_array()) {
        let names: Vec<&str> = arr
            .iter()
            .filter_map(|item| {
                item.get("name")
                    .and_then(|n| n.as_str())
                    .map(|s| s.trim())
                    .filter(|s| !s.is_empty())
            })
            .collect();
        if !names.is_empty() {
            return names.join(" / ");
        }
    }
    obj.get("artist")
        .and_then(|v| v.as_str())
        .unwrap_or_default()
        .trim()
        .to_string()
}

fn extract_cover_url(obj: &serde_json::Map<String, Value>) -> Option<String> {
    for key in ["url_cover", "cover", "url_pic", "pic_url"] {
        if let Some(v) = obj.get(key) {
            if let Some(s) = v.as_str() {
                if !s.trim().is_empty() {
                    return Some(s.trim().to_string());
                }
            }
            if let Some(img_obj) = v.as_object() {
                if let Some(urls) = img_obj.get("urls").and_then(|u| u.as_array()) {
                    if let Some(first) = urls
                        .iter()
                        .filter_map(|x| x.as_str())
                        .find(|s| !s.trim().is_empty())
                    {
                        let uri = img_obj.get("uri").and_then(|u| u.as_str()).unwrap_or_default();
                        if first.contains("~tplv")
                            || uri.is_empty()
                            || first.ends_with(".jpeg")
                            || first.ends_with(".jpg")
                            || first.ends_with(".png")
                            || first.ends_with(".webp")
                        {
                            return Some(first.trim().to_string());
                        }
                        let prefix = img_obj
                            .get("template_prefix")
                            .and_then(|p| p.as_str())
                            .unwrap_or_default();
                        if !prefix.is_empty() {
                            return Some(format!("{prefix}{uri}~c5_300x300.jpeg"));
                        }
                        return Some(first.trim().to_string());
                    }
                }
            }
        }
    }
    None
}
