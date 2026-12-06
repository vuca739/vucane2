# Phim Legacy (Android)

Bản Android của Phim Legacy (iOS). Kotlin, giao diện dựng bằng code.

## Build ra APK

**Cách 1 – GitHub (không cần cài gì):**
1. Tạo repo mới trên GitHub, upload toàn bộ thư mục này (giữ nguyên `.github`).
2. Vào tab **Actions** → chạy **Build APK** (tự chạy khi push).
3. Tải file `PhimLegacy-apk` ở mục Artifacts, giải nén ra `app-release.apk`.

**Cách 2 – Android Studio:** mở thư mục này → *Build > Build APK(s)*.

Cài APK lên máy: bật "Cài đặt ứng dụng không rõ nguồn gốc".

## Cài đặt: sửa & cập nhật link
- Ô link (API, M3U) mặc định bị khoá.
- Bấm biểu tượng bánh răng để mở khoá chỉnh sửa (bấm lại để huỷ).
- Bấm dấu tích bên cạnh để cập nhật/lưu lại.
"# vucane2" 

## Tính năng mới
- **Bộ lọc kết hợp** (nút ⚙ Bộ lọc ở tab Phim): chọn cùng lúc nhiều thể loại + quốc gia + năm + ngôn ngữ (+ từ khoá ở ô tìm kiếm). Có thêm chip **Năm** để lọc nhanh.
- **Tiến trình xem**: app nhớ phút đang xem dở của từng tập, tự tiếp tục khi mở lại, hiện giờ/thanh tiến trình ở danh sách tập và nút "Tiếp tục xem".
- **Nhập/Xuất log** (Cài đặt → Dữ liệu cá nhân): sao lưu theo dõi, lịch sử, tiến trình ra file `.json`; nhập lại có thể gộp hoặc ghi đè.
- **Truyền hình**: nguồn M3U mặc định `khanh71/All-In-One-IPTV`; kênh hiển thị 2–4 cột; tự kiểm tra các kênh đang hiện và kéo tới đâu kiểm tra tới đó (chấm xanh = xem được, đỏ = lỗi, xám = chưa kiểm tra, nhớ kết quả 6 giờ). Nút **Kiểm tra tất cả** quét toàn bộ, chạm vào chấm để kiểm tra lại một kênh, nút **Ẩn kênh lỗi** để bỏ kênh đỏ khỏi danh sách.
