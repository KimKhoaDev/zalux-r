<p align="center">
  <img src="assets/zalux.png" alt="Zalux Android" width="120" />
</p>

<h1 align="center">Zalux Android (<code>zalux-r</code>)</h1>

<p align="center">
  <strong>Ứng dụng nhắn tin &amp; gọi điện Zalo nhẹ viết bằng Rust + Jetpack Compose (Liquid Glass) cho điện thoại &amp; đồng hồ thông minh Android 7.0+.</strong><br/>
  Fork tối ưu cho Android từ <a href="https://github.com/todo-laterx/zalux-r">todo-laterx/zalux-r</a>.
</p>

<p align="center">
  <a href="https://github.com/KimKhoaDev/zalux-r/releases/latest"><strong>Tải APK mới nhất</strong></a> ·
  <a href="https://github.com/KimKhoaDev/zalux-r/releases"><strong>Ghi chú phát hành</strong></a> ·
  <a href="https://github.com/KimKhoaDev/zalux-r/actions"><strong>CI Builds</strong></a> ·
  <a href="https://github.com/KimKhoaDev/zalux-r/issues"><strong>Báo lỗi</strong></a>
</p>

---

## Tính năng chính

- **Nhẹ & mượt (Rust core + Jetpack Compose):** Chạy trực tiếp trên **Android 7.0+ (API 24+)**, hỗ trợ cả `arm64-v8a` và `armeabi-v7a`, tự động thích ứng bố cục cho **điện thoại, máy tính bảng và smartwatch (màn tròn/vuông)**.
- **Giao diện Liquid Glass (Kyant0):**
  - Thanh tìm kiếm nổi trên nền chuyển sắc mờ dần (progressive blur) tích hợp tìm trò chuyện & tin nhắn.
  - Thanh tab dưới nổi trên điện thoại/tablet và **gắn sát đáy (docked)** gọn gàng ở chế độ smartwatch.
  - Cài đặt phân theo từng mục (`Thông báo & Âm thanh`, `Giao diện`, `Tin nhắn`, `Dữ liệu & Cập nhật`), hỗ trợ chủ đề `Tự động / Tối / Sáng / OLED` và chỉnh cỡ chữ tin nhắn.
- **Nhắn tin & đa phương tiện:**
  - Gửi/nhận tin nhắn tức thì (optimistic UI + cập nhật danh sách hội thoại trong bộ nhớ).
  - Chọn & gửi **nhiều ảnh cùng lúc** (tối đa 10 ảnh), đính kèm tệp, ghi âm thoại, phản hồi (reply), biểu cảm, thu hồi, xoá, chuyển tiếp, ghim tin và bình chọn (poll).
  - Tự động nhận diện, làm nổi bật và bấm mở liên kết (URL).
  - Chip trả lời nhanh 1 chạm (`OK`, `Đang bận`, `Đã xem`) trên smartwatch.
- **Nghe gọi thoại & video 1:1 / nhóm:**
  - Âm thanh 2 chiều 16 kHz Opus + video H.264/HEVC giải mã phần cứng `MediaCodec`.
  - Tự động xoay video dọc đúng chiều khi gửi từ camera trước/sau, tự hạ băng thông (`320×240` @ `180 kbps`) khi ở chế độ đồng hồ.
  - Phân biệt chính xác cuộc gọi đi/đến, hiển thị tên & ảnh đại diện người gọi.
- **Âm thanh gốc Zalux & thông báo:**
  - Tích hợp sẵn toàn bộ **25 âm báo & nhạc chuông gốc** của Zalux (14 âm báo, 11 nhạc chuông) có nghe thử ngay trong Cài đặt.
  - Không hiển thị thông báo "chạy trong nền" gây phiền.
- **Sao lưu & tự cập nhật trong ứng dụng:**
  - Sao lưu/khôi phục dữ liệu ra bộ nhớ ngoài (ngoài `Android/data`, tự động xử lý DB khi bị lỗi).
  - Tự động kiểm tra bản phát hành mới từ GitHub Releases và tải/cài APK trực tiếp trong app (`Cài đặt → Dữ liệu & Cập nhật → Kiểm tra cập nhật`).

---

## Cài đặt

1. Tải `zalux-android.apk` tại trang [**Releases mới nhất**](https://github.com/KimKhoaDev/zalux-r/releases/latest).
2. Cài đặt APK trên điện thoại hoặc smartwatch Android 7.0+ (bật cho phép cài đặt từ nguồn không xác định nếu được hỏi).
3. Mở Zalux và quét mã QR bằng Zalo để đăng nhập.

> **Lưu ý chữ ký APK:** CI lưu cache keystore (`zalux-ci-keystore-v1`) để giữ nguyên chữ ký giữa các bản build gần nhau. Để giữ chữ ký cố định vĩnh viễn khi tự cập nhật, hãy cấu hình GitHub Secret `ZALUX_KEYSTORE_BASE64` (cùng mật khẩu/alias tương ứng) trong repo.

---

## Biên dịch từ mã nguồn

Yêu cầu: **JDK 21**, **Android SDK & NDK**, **Rust toolchain** (`aarch64-linux-android`, `armv7-linux-androideabi`), và **`cargo-ndk`**.

```bash
# 1. Biên dịch thư viện Rust JNI cho Android
cargo ndk -t arm64-v8a -t armeabi-v7a -p 24 -o android/app/src/main/jniLibs \
  build --release -p zalo-android

# 2. Build APK Release
cd android && ./gradlew assembleRelease
```

APK đầu ra nằm tại `android/app/build/outputs/apk/release/`. Workflow [.github/workflows/android.yml](.github/workflows/android.yml) tự động build và phát hành GitHub Release mỗi khi push lên `main`.

---

## Giấy phép & Ghi nhận

- Mã nguồn gốc: [**todo-laterx/zalux-r**](https://github.com/todo-laterx/zalux-r).
- Phát hành theo giấy phép **GNU GPL v3.0 (`GPL-3.0-only`)** — xem [LICENSE](LICENSE).
