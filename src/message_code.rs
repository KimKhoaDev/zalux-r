//! Dấu ` là văn bản thường trên đường truyền. Chỉ diễn giải cặp dấu hoàn chỉnh.
use std::ops::Range;

#[derive(Debug, PartialEq)]
pub(crate) struct Span {
    pub source: Range<usize>,
    pub body: Range<usize>,
    pub block: bool,
}

pub(crate) fn spans(text: &str) -> Vec<Span> {
    let mut result = Vec::new();
    let mut at = 0;
    while let Some(pos) = text[at..].find('`') {
        let start = at + pos;
        let count = text[start..].bytes().take_while(|&b| b == b'`').count();
        at = start + count;
        if count != 1 && count != 3 {
            continue;
        }
        let block = count == 3;
        let delimiter = &text[start..at];
        let Some(offset) = text[at..].find(delimiter) else {
            break;
        };
        let end = at + offset;
        let mut from = at;
        let mut body = &text[at..end];
        if !block && (body.contains('\n') || text[end..].starts_with("``")) {
            continue;
        }
        // Cho phép tên ngôn ngữ trên dòng mở, ví dụ ```sql.
        if block {
            if let Some((lang, rest)) = body.split_once('\n') {
                if lang
                    .trim()
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || b"+#_-".contains(&b))
                {
                    from += lang.len() + 1;
                    body = rest;
                }
            }
            body = body
                .strip_suffix("\r\n")
                .or_else(|| body.strip_suffix('\n'))
                .unwrap_or(body);
        }
        at = end + count;
        if !body.trim().is_empty() {
            result.push(Span {
                source: start..at,
                body: from..from + body.len(),
                block,
            });
        }
    }
    result
}

/// Che mã bằng khoảng trắng cùng số byte để các bộ dò URL, emoji và @mention
/// vẫn trả về đúng vị trí byte trong chuỗi gốc. Không dùng bản này để tính UTF-16.
pub(crate) fn prose(text: &str) -> std::borrow::Cow<'_, str> {
    let mut plain = std::borrow::Cow::Borrowed(text);
    for span in spans(text) {
        plain
            .to_mut()
            .replace_range(span.source.clone(), &" ".repeat(span.source.len()));
    }
    plain
}

/// Giữ nguyên mã, chỉ chuyển đổi emoji trong phần văn bản bên ngoài.
pub(crate) fn wire_text(text: &str) -> String {
    use crate::emoji_shortcode::{convert_all_shortcodes, to_zalo_wire_emoticons};
    let convert = |s: &str| to_zalo_wire_emoticons(&convert_all_shortcodes(s));
    let codes = spans(text);
    if codes.is_empty() {
        return convert(text);
    }
    let mut out = String::with_capacity(text.len());
    let mut last = 0;
    for code in codes {
        out.push_str(&convert(&text[last..code.source.start]));
        out.push_str(&text[code.source.clone()]);
        last = code.source.end;
    }
    out.push_str(&convert(&text[last..]));
    out
}

/// Thay vùng chọn trong một lần để Ctrl+Z hoàn tác được cả cặp dấu.
pub(crate) fn toggle(text: &str, selection: Range<usize>) -> (Range<usize>, String, Range<usize>) {
    for code in spans(text) {
        if code.body == selection || code.source == selection {
            let value = &text[code.body];
            let start = code.source.start;
            return (code.source, value.to_owned(), start..start + value.len());
        }
    }
    let value = &text[selection.clone()];
    let (left, right) = if value.contains(['\n', '`']) {
        ("```\n", "\n```")
    } else {
        ("`", "`")
    };
    let start = selection.start + left.len();
    (
        selection,
        format!("{left}{value}{right}"),
        start..start + value.len(),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn toggle_roundtrips_selection_without_changing_neighboring_text() {
        for body in ["FREESHIP50", "echo `x", "SELECT 1;\n  SELECT 2;\n"] {
            let prefix = "Giảm 🐾 ";
            let mut text = format!("{prefix}{body} nhé");
            let original = text.clone();
            let selected = prefix.len()..prefix.len() + body.len();
            let (range, marked, inner) = toggle(&text, selected.clone());
            text.replace_range(range, &marked);
            assert_eq!(&text[inner.clone()], body);
            let (range, plain, final_selection) = toggle(&text, inner);
            text.replace_range(range, &plain);
            assert_eq!(text, original);
            assert_eq!(final_selection, selected);
        }
        assert_eq!(toggle("", 0..0), (0..0, "``".into(), 1..1));
    }

    #[test]
    fn preserve_indentation_and_unicode_around_code() {
        let text = "Mã `VUI-1`\n```sql\r\n  SELECT 'đẹp';\r\n\tGO\r\n```\n`x < y`";
        let found = spans(text);
        assert_eq!(
            found
                .iter()
                .map(|s| &text[s.body.clone()])
                .collect::<Vec<_>>(),
            ["VUI-1", "  SELECT 'đẹp';\r\n\tGO", "x < y"]
        );
        assert!(found[1].block);
        for line in ["chuỗi `lẻ", "```abc", "``", "`  `", "`x\ny`"] {
            assert!(spans(line).is_empty());
        }
    }

    #[test]
    fn emoji_conversion_skips_only_code() {
        let code = "`:D 😄`\n```\n  :D 😄\n```";
        assert_eq!(wire_text(&format!("😄 {code} 😄")), format!(":D {code} :D"));
    }
}
