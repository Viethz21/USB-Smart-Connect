# Máy trạng thái kết nối

`ConnectionStateMachine` là hàm thuần, `ConnectionCoordinator` là nơi duy nhất giữ trạng thái. Mọi sự kiện đi qua một hàng đợi nên không có hai chuyển đổi chạy cùng lúc.

| Trạng thái | Ý nghĩa |
|---|---|
| `DISCONNECTED` | Không có cáp |
| `USB_CONNECTED` / `CONNECTION_UNVERIFIED` | Có máy tính / chỉ thấy nguồn USB |
| `WAITING_USER_CONFIRMATION` | Đang hỏi |
| `CHARGING_ONLY` | Bộ sạc, hoặc bạn chọn "Không" |
| `CHECKING_PERMISSION` | Đã được phép, chuẩn bị chạy |
| `WAITING_FOR_USB` | Chờ máy tính cấu hình xong USB |
| `WAITING_FOR_ACCESSIBILITY` | Chờ dịch vụ trợ năng kết nối |
| `ENABLING_TETHERING` | Đang thao tác |
| `VERIFYING_TETHERING` | Đang đọc lại trạng thái |
| `RETRY_WAIT` | Chờ trước lần thử kế tiếp |
| `TETHERING_ACTIVE` | Hệ thống xác nhận đang bật |
| `TETHERING_UNVERIFIED` | Chưa xác nhận được, hoặc cần bạn thao tác |
| `DISABLING_TETHERING` | Đang tắt |
| `PERMISSION_REQUIRED` / `ERROR` | Thiếu quyền / thất bại |

## Quy tắc

- Mỗi lần cắm có mã phiên, mỗi thao tác có mã yêu cầu. Lựa chọn, tiến độ hoặc kết quả mang mã cũ bị bỏ qua.
- Mỗi phiên hỏi một lần và nhận một câu trả lời. Chỉ một thao tác chạy tại một thời điểm.
- "Không" hoặc **Hủy** dừng thao tác và mọi lần thử lại. Rút cáp kết thúc phiên sau 1 giây ổn định; trong 1 giây đó ứng dụng không nhấn công tắc.
- Đổi chức năng USB khi bật chia sẻ không tạo phiên mới.
- Khi không chắc cáp có còn là kết nối cũ, ứng dụng tạo phiên mới và hỏi, kể cả ở chế độ tự động.

Mỗi chuyển đổi được ghi kèm lý do trong nhật ký chẩn đoán.
