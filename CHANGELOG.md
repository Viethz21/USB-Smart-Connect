# Changelog

## 1.0.2 (26/12/2026)

### Tiếng Việt

Sửa lỗi khi chia sẻ ngay sau khi cắm cáp. Bản sửa chưa kiểm chứng trên máy OPPO.

- Chờ kết nối USB giữ ổn định 5 giây rồi mới hỏi. Nếu kết nối thay đổi, thời gian chờ tính lại từ đầu.
- Chế độ tự động, nút trong ứng dụng và mỗi lần thử lại cũng chờ như vậy.
- Trang chủ báo "Đã phát hiện USB, đang chờ ổn định…" trong lúc chờ.
- Giới hạn cho một thao tác tăng từ 15 lên 20 giây.

### English

Fixes the error when sharing right after plugging in. The fix is not yet verified on an OPPO phone.

- Waits until the USB connection has been stable for 5 seconds before asking. Any change restarts the wait.
- Automatic mode, the in-app button and every retry wait in the same way.
- The home screen shows "USB detected, waiting for it to settle…" meanwhile.
- One operation may now take up to 20 seconds instead of 15.

## 1.0.1 (25/12/2026)

### Tiếng Việt

Cải thiện độ ổn định của lần kết nối USB đầu tiên. Chưa kiểm chứng trên máy OPPO.

- Hỏi lại khi cáp được cắm trong lúc ứng dụng đã bị hệ thống dừng. Trước đây phải rút ra cắm lại.
- Nhận đúng tín hiệu chia sẻ mạng của Android.
- Không còn bỏ sót kết nối do đọc trạng thái nguồn quá sớm.
- Chờ USB và dịch vụ trợ năng sẵn sàng trước khi thao tác.
- Tự thử lại tối đa 3 lần trong 15 giây với lỗi tạm thời. Không nhấn lại công tắc khi chưa rõ trạng thái.
- Thêm nút Thử lại, nút Hủy và màn hình Chẩn đoán.
- Giữ nguyên cài đặt và lịch sử khi cập nhật.

### English

Improves the reliability of the first USB connection. Not yet verified on an OPPO phone.

- Asks again when a cable was plugged in while the system had stopped the app. This used to require replugging.
- Receives Android's tethering status correctly.
- No longer misses a connection because the power state was read too early.
- Waits for USB and the accessibility service to be ready before acting.
- Retries temporary failures up to 3 times within 15 seconds, and never taps the switch again while its state is unknown.
- Adds a Try again button, a Cancel button and a Diagnostics screen.
- Keeps settings and history when updating.

## 1.0.0

Phiên bản đầu tiên. / First release.
