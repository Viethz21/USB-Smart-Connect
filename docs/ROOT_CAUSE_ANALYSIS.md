# Phân tích nguyên nhân: lần cắm USB đầu tiên không ổn định (1.0.0)

Ngày: 25/12/2026. Môi trường: APK 1.0.0 đã phát hành, emulator Android 17 (API 37). **Chưa có nhật ký từ máy OPPO**, nên chưa thể khẳng định lỗi nào dưới đây là lỗi bạn gặp trên máy đó.

## Triệu chứng

Cắm cáp lần đầu: không có câu hỏi, hoặc bật chia sẻ thất bại. Rút ra cắm lại thì được.

## Đã xác nhận trên emulator với APK 1.0.0

### 1. Cáp cắm khi tiến trình đã chết bị coi là phiên cũ

- **Tái hiện:** cắm nguồn USB (có hỏi) → buộc dừng ứng dụng → rút, cắm lại → mở ứng dụng. Kết quả: **không hỏi**. Rút ra cắm lại: **hỏi**. Đây đúng là triệu chứng được báo.
- **Nguyên nhân:** `DataStoreSessionStore.restore()` khôi phục phiên cũ kèm cờ `handled=true` mà không biết cáp đã được rút. Chỉ sự kiện rút cáp mới tạo phiên mới.
- **Sửa:** nếu tiến trình ngừng quá 5 giây, hoặc không rõ ngừng bao lâu, phiên cũ bị coi là không chắc chắn và ứng dụng hỏi lại. Khoảng ngừng theo dõi trong cùng tiến trình cũng được xử lý như vậy.

### 2. Tín hiệu trạng thái chia sẻ bị Android chặn

- **Bằng chứng:** `dumpsys activity broadcasts` ghi `SKIPPED ... Exported Denial: ... TETHER_STATE_CHANGED ... (uid=1073)` cho ứng dụng, trong khi Cài đặt nhận được.
- **Nguyên nhân:** receiver đăng ký `RECEIVER_NOT_EXPORTED`, nhưng dịch vụ tethering chạy dưới uid `network_stack`, không phải `system`. Bộ thử 1.0.0 phát tín hiệu bằng quyền root nên không lộ lỗi.
- **Ảnh hưởng:** không biết việc bật đã thành công, hoặc giữ trạng thái cũ. Android 16 trở lên có thêm callback riêng nên ít bị ảnh hưởng. Ảnh hưởng chính được suy ra là ở Android 15 trở xuống, chưa đo trên các phiên bản đó.
- **Sửa:** đăng ký riêng tín hiệu này với `RECEIVER_EXPORTED` (chỉ hệ thống được phép phát) và đọc lại trạng thái trước mọi quyết định. Bản 1.0.1 nhận `DELIVERED`.

### 3. Trạng thái nguồn bị đọc quá sớm

- **Bằng chứng:** với 1.0.0, 3 trong 11 lần cắm nguồn USB không được phát hiện. Với 1.0.1: 0 trong 16.
- **Nguyên nhân (theo mã nguồn):** khi nhận `POWER_CONNECTED`, ứng dụng đọc trạng thái pin một lần, lúc hệ thống có thể chưa cập nhật.
- **Lưu ý:** phép đo dùng nguồn giả lập, không có `USB_STATE`. Trên máy thật, `USB_STATE` đến sau sẽ khiến ứng dụng đọc lại, nên lỗi này có thể hiếm hơn.
- **Sửa:** đọc lại sau 0,5 giây và 2 giây.

## Xác nhận qua mã nguồn và test JVM

| Khiếm khuyết trong 1.0.0 | Sửa trong 1.0.1 |
|---|---|
| Nhấn "Có" khi tiến trình vừa khởi động: chưa đọc được cổng USB nên báo "Chưa cắm cáp" ngay | Chờ tối đa 3 giây |
| Lỗi tạm thời kết thúc luôn phiên. Không hỏi lại, thông báo lỗi không có nút thử lại | Tối đa 3 lần thử, thêm nút **Thử lại** |
| Công tắc mờ quá 4 giây (Android chưa cấu hình xong USB) là lỗi vĩnh viễn | Lỗi tạm thời, được thử lại |
| Bỏ qua trường `configured`, chỉ xét `connected` | Chờ máy tính cấu hình xong rồi mới thao tác |
| Đã cấp quyền trợ năng nhưng dịch vụ chưa kết nối bị coi là "đang tắt" | Chờ dịch vụ tối đa 3 giây |
| API của Android bị ghi nhớ là "từ chối" kể cả với lỗi tạm thời | Chỉ ghi nhớ lỗi lâu dài |

## Bổ sung cho 1.0.2

Người dùng báo: với 1.0.1, chia sẻ ngay sau khi cắm cáp gây lỗi. 1.0.1 hỏi chỉ 0,4 giây sau khi máy tính nhận điện thoại. Điều này phù hợp với giả thuyết hai máy còn đang thiết lập kết nối, nhưng chưa có nhật ký để xác nhận. 1.0.2 chờ cổng USB đứng yên 5 giây; con số này là ước lượng.

## Nghi ngờ, chưa xác minh

- Windows cài trình điều khiển RNDIS ở lần cắm đầu nên chậm hơn các lần sau.
- Hộp thoại chọn chế độ USB của ColorOS che trang Cài đặt hoặc đặt lại chức năng USB.
- ColorOS dừng ứng dụng chạy nền. Đây là điều kiện làm lỗi 1 xuất hiện.

## Giả thuyết đã loại bỏ

- *Lọc nhiễu quá ngắn làm mất sự kiện:* test cho thấy các sự kiện dồn dập vẫn quy về một kết nối.
- *Nhấn "Có" hai lần tạo hai thao tác:* đã được chặn từ 1.0.0.

## Cần làm để kết luận

Thu nhật ký trên máy OPPO theo [DIAGNOSTIC_GUIDE.md](DIAGNOSTIC_GUIDE.md), cho cả lần cắm đầu và lần cắm lại.
