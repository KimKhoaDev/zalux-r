//! Mã có thể sao chép chỉ tồn tại trong bong bóng, không đổi dữ liệu tin nhắn.
use super::{
    api, escape_html_plain, icon, px, social_actions, t, App, AppStore, Entity, IconKind,
    MouseButton, Palette, TextLinkPart, TextView,
};
use crate::message_code;
use gpui::{div, prelude::*, AnyElement, ElementId, SharedString};
use std::collections::HashMap;

/// Chỉ tách link hoặc sprite ở ngoài mã. Giữ cả cặp dấu cho Codes::append.
fn split_around_code<'a, T>(
    text: &'a str,
    split: impl Fn(&'a str) -> Vec<T>,
    literal: impl Fn(&'a str) -> T,
) -> Vec<T> {
    let spans = message_code::spans(text);
    if spans.is_empty() {
        return split(text);
    }
    let mut out = Vec::new();
    let mut at = 0;
    for span in spans {
        out.extend(split(&text[at..span.source.start]));
        at = span.source.end;
        out.push(literal(&text[span.source]));
    }
    out.extend(split(&text[at..]));
    out
}

pub(super) fn urls(text: &str) -> Vec<TextLinkPart<'_>> {
    split_around_code(text, super::split_urls, TextLinkPart::Plain)
}

pub(super) fn emoji(text: &str) -> Vec<api::EmojiPart> {
    split_around_code(text, api::tokenize_emoji, |s| {
        api::EmojiPart::Text(s.to_owned())
    })
}

fn label(word: &str) -> bool {
    matches!(word, "mã" | "Mã" | "MÃ" | "mÃ")
        || ["code", "giftcode", "voucher", "coupon", "promocode"]
            .iter()
            .any(|s| word.eq_ignore_ascii_case(s))
}

fn voucher(word: &str, labelled: bool) -> bool {
    if !(4..=32).contains(&word.len())
        || !word.starts_with(|c: char| c.is_ascii_alphanumeric())
        || !word.ends_with(|c: char| c.is_ascii_alphanumeric())
        || !word
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_'))
        || !word.bytes().any(|b| b.is_ascii_alphabetic())
    {
        return false;
    }
    let digits = word.bytes().filter(u8::is_ascii_digit).count();
    let uppercase = !word.bytes().any(|b| b.is_ascii_lowercase());
    if labelled {
        digits != 0 || uppercase
    } else {
        // Mã đứng riêng: tránh nhận cả chuỗi số, mã vận đơn dài và từ viết tắt.
        uppercase
            && word.len() >= 6
            && (1..=4).contains(&digits)
            && word.bytes().filter(u8::is_ascii_uppercase).count() >= 4
    }
}

fn separator(c: char) -> bool {
    c.is_whitespace() || matches!(c, ':' | ',' | ';' | '|')
}

/// Liên kết nội bộ chỉ mang chỉ số. Dữ liệu sao chép lấy từ chính đoạn chữ đã vẽ.
#[derive(Default)]
pub(super) struct Codes {
    targets: Vec<String>,
    disabled: bool,
}

impl Codes {
    pub(super) fn new(store: &Entity<AppStore>, cx: &App) -> Self {
        Self {
            disabled: store.read(cx).select_mode,
            ..Self::default()
        }
    }

    fn add(&mut self, html: &mut String, code: &str) {
        use std::fmt::Write;
        let _ = write!(
            html,
            r#"<a href="zalux-copy://{}"><code>"#,
            self.targets.len()
        );
        super::append_escaped_html(html, code);
        html.push_str("</code></a>");
        self.targets.push(code.to_owned());
    }

    fn smart(&mut self, html: &mut String, text: &str) {
        let mut label_seen = false;
        let mut discount = false;
        let mut start = 0;
        let mut at = 0;
        let trimmed = text.trim();
        for token in text.split_inclusive(separator) {
            let word = token.trim_end_matches(separator);
            let code = word.trim_end_matches(['.', '!', '?']);
            if !word.is_empty() {
                let after_discount = discount && matches!(word, "giá" | "Giá" | "GIÁ");
                discount = label_seen && matches!(word, "giảm" | "Giảm" | "GIẢM");
                if !discount
                    && !after_discount
                    && (label_seen || word == trimmed)
                    && voucher(code, label_seen)
                {
                    super::append_escaped_html(html, &text[start..at]);
                    self.add(html, code);
                    start = at + code.len();
                    label_seen = token.ends_with([',', ';', '|']);
                } else {
                    label_seen = after_discount || label(word);
                }
            }
            at += token.len();
        }
        super::append_escaped_html(html, &text[start..]);
    }

    pub(super) fn append(&mut self, html: &mut String, text: &str) {
        if self.disabled {
            super::append_escaped_html(html, text);
            return;
        }
        let mut at = 0;
        for span in message_code::spans(text) {
            self.smart(html, &text[at..span.source.start]);
            self.add(html, &text[span.body]);
            at = span.source.end;
        }
        self.smart(html, &text[at..]);
    }

    pub(super) fn is_empty(&self) -> bool {
        self.targets.is_empty()
    }

    fn target(&self, href: &str) -> Option<&str> {
        let index = href.strip_prefix("zalux-copy://")?.parse::<usize>().ok()?;
        self.targets.get(index).map(String::as_str)
    }

    pub(super) fn bind(
        self,
        view: TextView,
        store: &Entity<AppStore>,
        mentions: Option<HashMap<String, api::GroupMember>>,
        cx: &App,
    ) -> TextView {
        let lang = store.read(cx).lang();
        let view = if self.is_empty() {
            view
        } else {
            view.inline_code_style(div().py(px(3.)).rounded(px(4.)).style().clone())
                .link_tooltip(move |url, window, cx| {
                    let tip = if url.starts_with("zalux-copy://") {
                        t(lang, "Bấm để sao chép", "Click to copy")
                    } else if url.starts_with("zalux-mention://") {
                        t(lang, "Xem thông tin", "View profile")
                    } else {
                        url.as_ref()
                    };
                    super::Tooltip::new(tip.to_owned()).build(window, cx)
                })
        };
        let store = store.clone();
        view.on_link_click(move |href, event, _, cx| {
            let href = href.as_ref();
            if let Some(code) = self.target(href) {
                if store.read(cx).select_mode
                    || !matches!(event, gpui::ClickEvent::Mouse(click)
                    if click.up.button == MouseButton::Left && click.up.click_count == 1)
                {
                    return;
                }
                copy(&store, code, cx);
            } else if let Some(member) = mentions.as_ref().and_then(|m| m.get(href)) {
                social_actions::open_person_card(store.clone(), member.clone(), cx);
            } else if href.starts_with("http://") || href.starts_with("https://") {
                crate::app::open_external(href);
            }
        })
    }
}

fn copy(store: &Entity<AppStore>, code: &str, cx: &mut App) {
    let ok = crate::app::copy_to_clipboard(code);
    store.update(cx, |s, cx| {
        let message = if ok {
            t(s.lang(), "Đã sao chép", "Copied")
        } else {
            t(s.lang(), "Không thể sao chép", "Could not copy")
        };
        s.show_toast(message, !ok, cx);
    });
}

fn block(store: &Entity<AppStore>, code: &str, width: f32, pal: Palette, cx: &App) -> AnyElement {
    let lang = store.read(cx).lang();
    let value = code.to_owned();
    let columns = code
        .lines()
        .map(|line| {
            line.chars()
                .map(|c| match c {
                    '\t' => 4,
                    c if !c.is_ascii() => 2,
                    _ => 1,
                })
                .sum::<usize>()
        })
        .max()
        .unwrap_or_default();
    let content_w = (columns as f32 * 8.8 + 28.).max(width - 2.);
    let html = format!("<pre><code>{}\n</code></pre>", escape_html_plain(code));
    let style = div()
        .p(px(10.))
        .border_0()
        .text_size(px(13.))
        .bg(pal.surface2)
        .style()
        .clone();
    let st = store.clone();
    div()
        .w(px(width))
        .max_w_full()
        .min_w_0()
        .rounded(px(9.))
        .overflow_hidden()
        .border_1()
        .border_color(pal.border)
        .bg(pal.surface2)
        .flex()
        .flex_col()
        .child(
            div()
                .flex()
                .items_center()
                .justify_between()
                .pl(px(11.))
                .pr(px(5.))
                .py(px(4.))
                .text_size(px(12.))
                .text_color(pal.muted)
                .border_b_1()
                .border_color(pal.border)
                .child(t(lang, "Mã nguồn", "Code"))
                .when(!store.read(cx).select_mode, |row| {
                    row.child(
                        div()
                            .id("copy")
                            .flex()
                            .items_center()
                            .gap(px(5.))
                            .px(px(7.))
                            .py(px(4.))
                            .rounded(px(5.))
                            .cursor_pointer()
                            .hover(move |s| s.bg(pal.surface3))
                            .child(icon(IconKind::Copy, 13., pal.text2))
                            .child(t(lang, "Sao chép", "Copy"))
                            .on_click(move |_, _, cx| {
                                cx.stop_propagation();
                                copy(&st, &value, cx);
                            }),
                    )
                }),
        )
        .child(
            div()
                .id("code-scroll")
                .w_full()
                .min_w_0()
                .overflow_x_scroll()
                .child(
                    div().w(px(content_w)).flex_shrink_0().child(
                        TextView::html("code-text", html)
                            .selectable(true)
                            .text_color(pal.text)
                            .style(
                                gpui_component::text::TextViewStyle::default().code_block(style),
                            ),
                    ),
                ),
        )
        .into_any_element()
}

/// Tách khối trước khi nhận diện mention, emoji hoặc link trong phần văn bản thường.
#[allow(clippy::too_many_arguments)]
pub(super) fn blocks(
    store: &Entity<AppStore>,
    text: &str,
    mentions: &[api::MentionSpan],
    members: &api::GroupMemberIndex,
    size: f32,
    width: f32,
    pal: Palette,
    idx: usize,
    cx: &mut App,
) -> Option<AnyElement> {
    if !text.contains("```") {
        return None;
    }
    let spans = message_code::spans(text);
    if !spans.iter().any(|s| s.block) {
        return None;
    }
    let mut col = div()
        .id(("code-message", idx))
        .flex()
        .flex_col()
        .gap(px(5.))
        .max_w(px(width));
    let mut at = 0;
    let mut utf16 = 0;
    for span in spans.iter().filter(|s| s.block).map(Some).chain([None]) {
        let end = span.map_or(text.len(), |s| s.source.start);
        let part = &text[at..end];
        let plain = part
            .strip_prefix('\n')
            .unwrap_or(part)
            .trim_end_matches('\n');
        let offset = utf16 + usize::from(part.starts_with('\n'));
        let limit = offset + plain.encode_utf16().count();
        if !plain.is_empty() {
            let local: Vec<_> = mentions
                .iter()
                .filter(|m| m.pos >= offset && m.pos.saturating_add(m.len) <= limit)
                .map(|m| api::MentionSpan {
                    pos: m.pos - offset,
                    ..m.clone()
                })
                .collect();
            col = col.child(
                div()
                    .id(("text", at))
                    .child(super::render_mention_rich_text(
                        store, plain, &local, members, size, width, pal.text, pal, idx, cx,
                    )),
            );
        }
        if let Some(s) = span {
            col = col.child(div().id(("block", end)).child(block(
                store,
                &text[s.body.clone()],
                width,
                pal,
                cx,
            )));
            utf16 += text[at..s.source.end].encode_utf16().count();
            at = s.source.end;
        }
    }
    Some(col.into_any_element())
}

/// Văn bản xen giữa sprite emoji và URL vốn được dựng bằng các div rời.
#[allow(clippy::too_many_arguments)]
pub(super) fn inline(
    store: &Entity<AppStore>,
    plain: &str,
    size: f32,
    height: gpui::Pixels,
    color: gpui::Hsla,
    seed: u64,
    line: usize,
    token: usize,
    cx: &App,
) -> Option<AnyElement> {
    let mut codes = Codes::new(store, cx);
    let mut html = String::new();
    codes.append(&mut html, plain);
    if codes.is_empty() {
        return None;
    }
    let id = ElementId::Name(SharedString::from(format!("code-{seed:x}-{line}-{token}")));
    Some(
        div()
            .w(px(super::estimate_inline_run_px(plain, size, 514.)))
            .max_w_full()
            .min_w_0()
            .child(
                codes
                    .bind(TextView::html(id, html), store, None, cx)
                    .selectable(true)
                    .text_size(px(size))
                    .text_color(color)
                    .line_height(height),
            )
            .into_any_element(),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn copies_only_the_clicked_code_without_punctuation() {
        let mut codes = Codes::default();
        let mut html = String::new();
        codes.append(&mut html, "Mã giảm giá: Save-30, FLASH_20! `mã & <x>`");
        assert_eq!(codes.targets, ["Save-30", "FLASH_20", "mã & <x>"]);
        assert_eq!(codes.target("zalux-copy://1"), Some("FLASH_20"));
        assert_eq!(codes.target("zalux-copy://3"), None);
        assert_eq!(codes.target("https://example.com/1"), None);
        assert!(html.contains("mã &amp; &lt;x&gt;"));
        assert!(html.contains("</a>! "));
        codes.append(&mut html, "SHOPEE100K");
        assert_eq!(codes.target("zalux-copy://3"), Some("SHOPEE100K"));
    }

    #[test]
    fn avoid_unrelated_text_and_disable_copy_in_selection_mode() {
        let mut codes = Codes::default();
        for line in [
            "Mã đơn hàng: DH1234",
            "Mã: 012345",
            "SPXVN0123456789A",
            "0901234567",
            "https://shop.vn/SALE10",
            "Còn 20 phần",
            "abc@SALE10",
            "<a href=\"zalux-copy://0\">Hello</a>",
        ] {
            let mut html = String::new();
            codes.append(&mut html, line);
            assert_eq!(html, escape_html_plain(line));
        }
        codes.disabled = true;
        codes.append(&mut String::new(), "Voucher: SALE10 `abc`");
        assert!(codes.is_empty());
    }

    #[test]
    fn inline_code_is_literal_next_to_a_real_url_and_a_mention() {
        let text = "`@All https://example.com/a :D` @All https://example.com/b";
        let segs = crate::ui::common::split_mentions(text, &[], &[]);
        let mut codes = Codes::default();
        let (html, _) = super::super::build_mention_rich_html(
            &segs,
            &api::GroupMemberIndex::default(),
            &mut codes,
        );
        assert_eq!(codes.targets, ["@All https://example.com/a :D"]);
        assert_eq!(html.matches("href=\"https://").count(), 1);
        assert!(html.contains("href=\"https://example.com/b\""));
        assert_eq!(
            super::super::extract_first_url(&message_code::prose(text)).as_deref(),
            Some("https://example.com/b")
        );
    }
}
