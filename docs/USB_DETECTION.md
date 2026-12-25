# Phát hiện USB

Ý nghĩa của từng tín hiệu nằm ở [TECHNICAL_FEASIBILITY.md](TECHNICAL_FEASIBILITY.md). Trang này mô tả cách 1.0.1 dùng chúng.

- **Trạng thái đã ổn định** (`LinkKind`) quyết định phiên và câu hỏi. Thời gian chờ: 5 giây không thay đổi sau khi cắm, 1 giây khi rút cáp.
- **Trạng thái tức thời** (`PortState`) quyết định có được thao tác không: `UNPLUGGED`, `POWER_ONLY`, `ENUMERATING` (máy tính chưa cấu hình xong), `CONFIGURED`.
- **Đọc lại từ hệ thống** diễn ra khi bắt đầu theo dõi, mở ứng dụng, dịch vụ trợ năng kết nối, 0,5 và 2 giây sau khi cắm hoặc rút, trước mỗi lần thử, và trước khi kết luận kết quả.
- Nếu máy không báo `configured`, ứng dụng dùng `connected`. Trước mỗi lần thử, ứng dụng chờ cổng USB đứng yên 5 giây, tối đa 7 giây, rồi vẫn thử nếu cổng chưa đứng yên.

Mọi giá trị thời gian nằm trong `ConnectionTiming.kt`. Đây là ước lượng, cần chỉnh theo nhật ký máy thật.
