//! Vẽ một đường bao cho cả dải, không kẻ viền giữa các nấc đã đi qua.
use super::Palette;
use gpui::{linear_color_stop, linear_gradient, point, px, Bounds, PathBuilder, Pixels, Window};

#[derive(Clone, Copy)]
pub enum Scale {
    Progressive,
    #[allow(dead_code)] // Các dãy không biểu thị độ lớn dùng nấc đều.
    Uniform,
    Bipolar,
}

#[derive(Clone, Copy)]
pub(super) struct Track {
    pub scale: Scale,
    pub last: usize,
    pub default: usize,
    pub selected: usize,
}

impl Track {
    fn radius(self, i: usize) -> f32 {
        match self.scale {
            Scale::Uniform => 5.2,
            Scale::Progressive => 4.2 + 2.6 * i as f32 / self.last as f32,
            Scale::Bipolar => {
                let span = self.default.max(self.last - self.default);
                4.8 + 1.6 * i.abs_diff(self.default) as f32 / span as f32
            }
        }
    }

    fn fill_range(self) -> (usize, usize) {
        let start = if matches!(self.scale, Scale::Bipolar) {
            self.default
        } else {
            0
        };
        (start.min(self.selected), start.max(self.selected))
    }

    pub(super) fn paint(self, bounds: Bounds<Pixels>, pal: Palette, window: &mut Window) {
        let spacing = f32::from(bounds.size.width) / self.last as f32;
        if spacing <= 0. {
            return;
        }
        // Thu đồng tỉ lệ khi khung quá hẹp để hai cung lõm không cắt nhau.
        let scale = (spacing / 20.).min(1.);
        let x = |i: usize| f32::from(bounds.left()) + i as f32 * spacing;
        let y = f32::from(bounds.center().y);
        for active in [false, true] {
            let (first, last) = if active {
                self.fill_range()
            } else {
                (0, self.last)
            };
            let h = if active { 2.4 } else { 2.1 } * scale;
            let f = if active { 3. } else { 2.6 } * scale;
            let radius = |i| {
                let extra = if !active {
                    0.
                } else if i == self.selected {
                    1.5
                } else {
                    0.55
                };
                (self.radius(i) + extra) * scale
            };
            // Tâm cung lõm cách tâm nấc r+f, cách trục thanh h+f.
            let join = |r: f32| {
                let dx = ((r + f).powi(2) - (h + f).powi(2)).sqrt();
                let k = r / (r + f);
                (dx, dx * k, (h + f) * k)
            };
            let outline = |y: f32| {
                let mut path = PathBuilder::fill();
                let pt = |x, y| point(px(x), px(y));
                path.move_to(pt(x(first) - radius(first), y));
                // Nửa trên từ trái qua phải, nửa dưới đối xứng theo chiều ngược lại.
                for (from, to, sign) in [(first, last, 1.), (last, first, -1.)] {
                    let mut i = from;
                    while i != to {
                        let j = if i < to { i + 1 } else { i - 1 };
                        let r = radius(i);
                        let (a, ax, ay) = join(r);
                        let (b, bx, by) = join(radius(j));
                        path.arc_to(
                            pt(r, r),
                            px(0.),
                            false,
                            true,
                            pt(x(i) + sign * ax, y - sign * ay),
                        );
                        path.arc_to(
                            pt(f, f),
                            px(0.),
                            false,
                            false,
                            pt(x(i) + sign * a, y - sign * h),
                        );
                        path.line_to(pt(x(j) - sign * b, y - sign * h));
                        path.arc_to(
                            pt(f, f),
                            px(0.),
                            false,
                            false,
                            pt(x(j) - sign * bx, y - sign * by),
                        );
                        i = j;
                    }
                    let r = radius(to);
                    path.arc_to(pt(r, r), px(0.), false, true, pt(x(to) + sign * r, y));
                }
                path.close();
                path.build()
            };
            // Mép sáng và bóng lệch chưa tới một pixel, không viền riêng từng nấc.
            let rim = if active {
                pal.accent.opacity(0.32)
            } else {
                pal.faint.opacity(0.2)
            };
            let offset = if active { 0.8 } else { -0.8 };
            if let Ok(edge) = outline(y + offset) {
                window.paint_path(edge, rim);
            }
            let Ok(path) = outline(y) else { continue };
            let (top, bottom) = if active {
                (pal.accent_grad_start, pal.accent_grad_end)
            } else {
                (pal.faint.opacity(0.62), pal.faint.opacity(0.36))
            };
            window.paint_path(
                path,
                linear_gradient(
                    180.,
                    linear_color_stop(top, 0.),
                    linear_color_stop(bottom, 1.),
                ),
            );
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn bipolar_fills_from_neutral_in_both_directions() {
        let mut track = Track {
            scale: Scale::Bipolar,
            last: 4,
            selected: 2,
            default: 2,
        };
        assert_eq!(track.fill_range(), (2, 2));
        assert_eq!(track.radius(0), track.radius(4));
        track.selected = 0;
        assert_eq!(track.fill_range(), (0, 2));
        track.selected = 3;
        assert_eq!(track.fill_range(), (2, 3));
        track.scale = Scale::Progressive;
        assert_eq!(track.fill_range(), (0, 3));
        assert!(track.radius(0) > 0. && track.radius(0) < track.radius(4));
        track.scale = Scale::Uniform;
        assert_eq!(track.radius(0), track.radius(4));
    }
}
