# Tương thích ColorOS

**Chưa phiên bản ColorOS nào được thử.** Cách thiết lập ở [COLOROS_SETUP_GUIDE.md](COLOROS_SETUP_GUIDE.md).

| Vấn đề có thể gặp | 1.0.1 xử lý |
|---|---|
| ColorOS dừng ứng dụng chạy nền | Khi chạy lại, đọc trạng thái hiện tại và hỏi lại nếu không chắc là cùng một lần cắm. Không phát hiện được cáp trong lúc bị dừng |
| Dịch vụ trợ năng kết nối chậm | Chờ tối đa 3 giây, sau đó mở trang để bạn tự bật |
| Lỗi khi chia sẻ ngay sau khi cắm (người dùng báo với 1.0.1) | Từ 1.0.2, chờ USB ổn định 5 giây rồi mới hỏi hoặc bật |
| Hộp thoại chọn chế độ USB che Cài đặt | Chờ và mở lại trang trong giới hạn 3 lần thử |
| Công tắc mờ lúc mới cắm | Thử lại trong giới hạn 20 giây |
| Nhãn công tắc khác | Báo không tìm thấy, bạn tự bật trên trang vừa mở |

Khi hộp thoại USB của ColorOS hiện ra, chọn **Chỉ sạc** hoặc đóng lại. Chọn chế độ khác sau khi bật chia sẻ có thể tắt nó.
