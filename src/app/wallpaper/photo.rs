//! Bản JPEG cục bộ không chứa đường dẫn hay EXIF. Luôn làm mờ từ bản này.
use std::io::{Cursor, Read};
use std::path::Path;
use std::sync::Arc;

use base64::{engine::general_purpose::STANDARD, Engine as _};
use gpui::RenderImage;
use image::{DynamicImage, ImageDecoder, ImageFormat, ImageReader, Limits};
use serde::{Deserialize, Serialize};

use crate::app::media_cache;

const MAX_BYTES: u64 = 16 * 1024 * 1024;
const EDGE: u32 = 1600;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Effects {
    pub opacity: u8,
    pub brightness: i8,
    pub blur: u8,
}

impl Default for Effects {
    fn default() -> Self {
        Self {
            opacity: 60,
            brightness: 0,
            blur: 0,
        }
    }
}

#[derive(Serialize, Deserialize)]
struct Saved {
    effects: Effects,
    jpeg: String,
}

struct Photo {
    jpeg: Arc<[u8]>,
    image: Arc<RenderImage>,
}

impl Drop for Photo {
    fn drop(&mut self) {
        media_cache::queue_drop_image(self.image.clone());
    }
}

#[derive(Clone)]
pub struct Picture {
    photo: Arc<Photo>,
    pub effects: Effects,
}

fn normalize(bytes: &[u8]) -> Option<Vec<u8>> {
    if bytes.len() as u64 > MAX_BYTES {
        return None;
    }
    let mut reader = ImageReader::new(Cursor::new(bytes))
        .with_guessed_format()
        .ok()?;
    if !matches!(
        reader.format()?,
        ImageFormat::Jpeg | ImageFormat::Png | ImageFormat::WebP
    ) {
        return None;
    }
    let mut limits = Limits::default();
    limits.max_image_width = Some(8192);
    limits.max_image_height = Some(8192);
    limits.max_alloc = Some(128 * 1024 * 1024);
    reader.limits(limits);
    let mut decoder = reader.into_decoder().ok()?;
    let (w, h) = decoder.dimensions();
    if w == 0 || h == 0 || u64::from(w) * u64::from(h) > 24_000_000 {
        return None;
    }
    let orientation = decoder.orientation().ok()?;
    let mut image = DynamicImage::from_decoder(decoder).ok()?;
    if w.max(h) > EDGE {
        image = image.thumbnail(EDGE, EDGE);
    }
    image.apply_orientation(orientation);
    if image.color().has_alpha() {
        let mut canvas =
            image::RgbaImage::from_pixel(image.width(), image.height(), image::Rgba([255; 4]));
        image::imageops::overlay(&mut canvas, &image, 0, 0);
        image = canvas.into();
    }
    let mut jpeg = Vec::new();
    image::codecs::jpeg::JpegEncoder::new_with_quality(&mut jpeg, 85)
        .encode_image(&image.into_rgb8())
        .ok()?;
    Some(jpeg)
}

impl Picture {
    pub fn image(&self) -> Arc<RenderImage> {
        self.photo.image.clone()
    }

    pub fn import(path: &Path) -> Option<Self> {
        let file = std::fs::File::open(path).ok()?;
        if !file.metadata().ok()?.is_file() {
            return None;
        }
        let mut bytes = Vec::new();
        file.take(MAX_BYTES + 1).read_to_end(&mut bytes).ok()?;
        Self::render(normalize(&bytes)?.into(), Effects::default())
    }

    fn render(jpeg: Arc<[u8]>, effects: Effects) -> Option<Self> {
        if effects.opacity > 100 || effects.brightness.unsigned_abs() > 50 || effects.blur > 16 {
            return None;
        }
        let mut reader = ImageReader::with_format(Cursor::new(&*jpeg), ImageFormat::Jpeg);
        let mut limits = Limits::default();
        limits.max_image_width = Some(EDGE);
        limits.max_image_height = Some(EDGE);
        reader.limits(limits);
        let mut pixels = reader.decode().ok()?;
        if effects.blur > 0 {
            pixels = pixels.fast_blur(f32::from(effects.blur));
        }
        let image = media_cache::render_image_from_rgba(
            pixels.width(),
            pixels.height(),
            pixels.into_rgba8().into_raw(),
        )?;
        Some(Self {
            photo: Arc::new(Photo { jpeg, image }),
            effects,
        })
    }

    pub fn adjust(&self, effects: Effects) -> Option<Self> {
        if self.effects.blur == effects.blur {
            Some(Self {
                photo: self.photo.clone(),
                effects,
            })
        } else {
            Self::render(self.photo.jpeg.clone(), effects)
        }
    }

    pub fn encode(&self) -> Result<String, serde_json::Error> {
        serde_json::to_string(&Saved {
            effects: self.effects,
            jpeg: STANDARD.encode(&self.photo.jpeg),
        })
    }

    pub fn decode(value: &str) -> Option<Self> {
        if value.len() > MAX_BYTES as usize {
            return None;
        }
        let saved: Saved = serde_json::from_str(value).ok()?;
        Self::render(STANDARD.decode(saved.jpeg).ok()?.into(), saved.effects)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample() -> Vec<u8> {
        let image = image::RgbImage::from_fn(64, 32, |x, _| {
            image::Rgb(if x < 32 { [255, 0, 0] } else { [0, 0, 255] })
        });
        let mut png = Cursor::new(Vec::new());
        image.write_to(&mut png, ImageFormat::Png).unwrap();
        png.into_inner()
    }

    #[test]
    fn roundtrip_blur_and_restore_preserve_source() {
        let original =
            Picture::render(normalize(&sample()).unwrap().into(), Effects::default()).unwrap();
        let effects = Effects {
            opacity: 80,
            brightness: -25,
            blur: 8,
        };
        let blurred = original.adjust(effects).unwrap();
        assert_ne!(original.image().as_bytes(0), blurred.image().as_bytes(0));
        let loaded = Picture::decode(&blurred.encode().unwrap()).unwrap();
        assert_eq!(loaded.effects, effects);
        assert_eq!(loaded.image().as_bytes(0), blurred.image().as_bytes(0));
        let restored = loaded.adjust(Effects::default()).unwrap();
        assert_eq!(restored.image().as_bytes(0), original.image().as_bytes(0));
    }

    #[test]
    fn switching_chat_and_reset_preview_keep_saved_background_separate() {
        use crate::app::wallpaper::{Editor, Wallpapers};
        let picture =
            Picture::render(normalize(&sample()).unwrap().into(), Effects::default()).unwrap();
        let mut w = Wallpapers {
            active: Some("a".into()),
            ..Default::default()
        };
        w.common.picture = Some(picture.clone());
        let mut custom = picture;
        custom.effects.opacity = 80;
        w.thread.picture = Some(custom);
        let reset = Editor {
            tid: w.active.clone(),
            dirty: true,
            ..Default::default()
        };
        assert_eq!(w.preview(&reset).unwrap().effects.opacity, 60);
        assert_eq!(w.current("a").unwrap().effects.opacity, 80);
        assert!(w.current("b").is_none());
        w.thread.picture = None;
        assert_eq!(w.current("a").unwrap().effects.opacity, 60);
        w.thread.loading = true;
        assert!(w.current("a").is_none());
        assert!(w.preview(&Editor::default()).is_none());
    }

    #[test]
    fn bounds_input_and_persisted_data() {
        assert!(normalize(b"bad image").is_none());
        assert!(normalize(&vec![0; MAX_BYTES as usize + 1]).is_none());
        assert!(Picture::decode("{}").is_none());
        let mut png = Cursor::new(Vec::new());
        DynamicImage::new_rgba8(3200, 32)
            .write_to(&mut png, ImageFormat::Png)
            .unwrap();
        let jpeg = normalize(png.get_ref()).unwrap();
        let decoder = image::codecs::jpeg::JpegDecoder::new(Cursor::new(&jpeg)).unwrap();
        assert_eq!(decoder.dimensions(), (1600, 16));
        assert!(Picture::render(
            jpeg.into(),
            Effects {
                blur: 255,
                ..Effects::default()
            }
        )
        .is_none());
    }
}
