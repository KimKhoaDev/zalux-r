//! Một phông giao diện riêng cho Zalux, dùng chung giữa các cửa sổ và tài khoản.
use std::{
    borrow::Cow,
    fs::{self, File},
    io::{Read, Write},
    path::Path,
    sync::{Mutex, RwLock},
};

use gpui::{SharedString, TextSystem};
use sha2::{Digest, Sha256};
use ttf_parser::{name_id, Face};

const FILE: &str = "custom.ttf";
const MAX_BYTES: usize = 8 * 1024 * 1024;
// GPUI giữ các phông đã đăng ký cho đến khi thoát. Không nạp lặp lại khi xem trước.
const SESSION_BYTES: usize = 32 * 1024 * 1024;
static REGISTERED: Mutex<Vec<([u8; 32], usize)>> = Mutex::new(Vec::new());
static FAMILY: RwLock<Option<SharedString>> = RwLock::new(None);

pub(crate) fn family() -> Option<SharedString> {
    FAMILY.read().ok()?.clone()
}

#[derive(Debug, PartialEq)]
pub(crate) enum FontError {
    Invalid,
    TooLarge,
    SessionFull,
    Io,
}

pub(crate) struct FontFile {
    bytes: Vec<u8>,
    pub name: String,
    legacy_name: Option<String>,
    pub missing_vietnamese: bool,
}

impl FontFile {
    pub fn read(path: &Path) -> Result<Self, FontError> {
        if !path
            .extension()
            .is_some_and(|e| e.eq_ignore_ascii_case("ttf"))
            || !path.is_file()
        {
            return Err(FontError::Invalid);
        }
        let file = File::open(path).map_err(|_| FontError::Io)?;
        let mut bytes = Vec::new();
        file.take(MAX_BYTES as u64 + 1)
            .read_to_end(&mut bytes)
            .map_err(|_| FontError::Io)?;
        if bytes.len() > MAX_BYTES {
            return Err(FontError::TooLarge);
        }
        if !bytes.starts_with(&[0, 1, 0, 0]) && !bytes.starts_with(b"true") {
            return Err(FontError::Invalid);
        }
        let face = Face::parse(&bytes, 0).map_err(|_| FontError::Invalid)?;
        let mut alphabet = ('A'..='Z').chain('a'..='z').chain('0'..='9').chain([' ']);
        if face.tables().glyf.is_none() || !alphabet.all(|c| face.glyph_index(c).is_some()) {
            return Err(FontError::Invalid);
        }
        // DirectWrite và fontdb có thể chọn hai tên khác nhau trong cùng một tệp.
        let family = |id| {
            face.names()
                .into_iter()
                .filter(|n| n.name_id == id && n.is_unicode() && n.name.len() <= 512)
                .filter_map(|n| n.to_string())
                .filter(|s| !s.trim().is_empty() && !s.contains(char::is_control))
                .min_by_key(|s| !s.is_ascii())
        };
        let legacy_name = family(name_id::FAMILY);
        let name = family(name_id::TYPOGRAPHIC_FAMILY)
            .or_else(|| legacy_name.clone())
            .ok_or(FontError::Invalid)?;
        let missing_vietnamese = "ăâđêôơưàáãèéìíòóõùúýĩũĂÂĐÊÔƠƯÀÁÃÈÉÌÍÒÓÕÙÚÝĨŨ"
            .chars()
            .chain('Ạ'..='ỹ')
            .any(|c| face.glyph_index(c).is_none());
        Ok(Self {
            bytes,
            name,
            legacy_name,
            missing_vietnamese,
        })
    }

    pub fn register(mut self, text: &TextSystem) -> Result<Self, FontError> {
        let digest: [u8; 32] = Sha256::digest(&self.bytes).into();
        let mut fonts = REGISTERED.lock().map_err(|_| FontError::Invalid)?;
        if !fonts.iter().any(|(hash, _)| hash == &digest) {
            if fonts.iter().map(|(_, n)| n).sum::<usize>() + self.bytes.len() > SESSION_BYTES {
                return Err(FontError::SessionFull);
            }
            text.add_fonts(vec![Cow::Owned(self.bytes.clone())])
                .map_err(|_| FontError::Invalid)?;
            fonts.push((digest, self.bytes.len()));
        }
        drop(fonts);
        let names = text.all_font_names();
        if !names.contains(&self.name) {
            self.name = self
                .legacy_name
                .take()
                .filter(|n| names.contains(n))
                .ok_or(FontError::Invalid)?;
        }
        Ok(self)
    }

    pub fn activate(&self) {
        *FAMILY.write().unwrap_or_else(|err| err.into_inner()) = Some(self.name.clone().into());
    }

    pub fn save(&self, dir: &Path) -> std::io::Result<()> {
        fs::create_dir_all(dir)?;
        let temp = dir.join(format!(
            ".custom-{}-{}.tmp",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_micros()
        ));
        let mut file = File::create_new(&temp)?;
        let result = file.write_all(&self.bytes).and_then(|_| file.sync_all());
        drop(file);
        let result = result.and_then(|_| fs::rename(&temp, dir.join(FILE)));
        if result.is_err() {
            let _ = fs::remove_file(temp);
        }
        result
    }
}

pub(crate) fn directory() -> std::path::PathBuf {
    crate::system::window_state::shell_data_dir().join("fonts")
}

pub(crate) fn startup_font() -> Option<FontFile> {
    (crate::system::window_state::settings().font_family == "custom")
        .then(|| FontFile::read(&directory().join(FILE)).ok())
        .flatten()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp(tag: &str) -> std::path::PathBuf {
        let dir = std::env::temp_dir().join(format!("zalux-font-{tag}-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn import_keeps_internal_family_when_original_is_removed() {
        let dir = temp("copy");
        let source = dir.join("không-phải-tên-phông.TTF");
        fs::write(
            &source,
            include_bytes!("../../../assets/fonts/BeVietnamPro-Regular.ttf"),
        )
        .unwrap();
        let font = FontFile::read(&source).unwrap();
        assert_eq!(font.name, "Be Vietnam Pro");
        assert!(!font.missing_vietnamese);
        fs::remove_file(source).unwrap();
        font.save(&dir).unwrap();
        let saved = FontFile::read(&dir.join(FILE)).unwrap();
        assert_eq!(saved.name, font.name);
        assert_eq!(saved.bytes, font.bytes);
        fs::remove_dir_all(dir).unwrap();
    }

    #[test]
    fn rejects_invalid_and_large_fonts_without_replacing_last_good_copy() {
        let dir = temp("reject");
        let path = dir.join("input.ttf");
        let src = include_bytes!("../../../assets/fonts/Inter-Regular.ttf");
        fs::write(&path, src).unwrap();
        FontFile::read(&path).unwrap().save(&dir).unwrap();
        fs::write(&path, &src[..64]).unwrap();
        assert!(matches!(FontFile::read(&path), Err(FontError::Invalid)));
        File::create(&path)
            .unwrap()
            .set_len(MAX_BYTES as u64 + 1)
            .unwrap();
        assert!(matches!(FontFile::read(&path), Err(FontError::TooLarge)));
        assert_eq!(FontFile::read(&dir.join(FILE)).unwrap().name, "Inter");
        fs::remove_dir_all(dir).unwrap();
    }
}
