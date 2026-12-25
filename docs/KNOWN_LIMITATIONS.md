# Giới hạn đã biết

- **Chưa thử trên máy OPPO thật.** Xem [TEST_REPORT_V1.0.1.md](TEST_REPORT_V1.0.1.md) để biết phần nào đã kiểm chứng.
- **Trên Android 14 trở lên, bạn có thể phải tự gạt công tắc.** Android gốc ẩn công tắc USB với dịch vụ trợ năng. Ứng dụng mở sẵn đúng trang và tự xác nhận sau khi bạn gạt. ColorOS có thể khác, cần thử trên máy. Shizuku là cách duy nhất tránh được bước này. Chi tiết ở [TECHNICAL_FEASIBILITY.md](TECHNICAL_FEASIBILITY.md).
- **Trang Cài đặt hiện ra trong giây lát** khi dùng phương thức Trợ năng. Android không cho ứng dụng thường bật chia sẻ USB mà không qua giao diện.
- **Phải mở khóa điện thoại.** Ở màn hình khóa, nút "Có" yêu cầu mở khóa trước. Chế độ tự động chờ đến khi bạn mở khóa.
- **Không phải lúc nào cũng phân biệt được máy tính và bộ sạc.** Mặc định ứng dụng chỉ hỏi khi có máy tính nhận diện điện thoại. Cáp chỉ sạc sẽ không kích hoạt câu hỏi.
- **ColorOS có thể dừng ứng dụng chạy nền.** Hãy làm theo [COLOROS_SETUP_GUIDE.md](COLOROS_SETUP_GUIDE.md). Sau khi bị Buộc dừng, ứng dụng chỉ hoạt động lại khi bạn mở nó.
- **Có thể hỏi lại sau khi hệ thống dừng ứng dụng**, dù cáp vẫn cắm. Android không cho biết cáp có bị rút trong lúc đó không, nên ứng dụng hỏi thay vì đoán, kể cả ở chế độ tự động.
- **Không có tự cập nhật.** Xem [APK_UPDATE_GUIDE.md](APK_UPDATE_GUIDE.md).
- **Luôn có thông báo theo dõi.** Android yêu cầu điều này với dịch vụ chạy nền. Tắt "Hiển thị thông báo trạng thái" chỉ chuyển sang dạng tối giản.
- **Nhãn tiếng Việt và tiếng Anh.** Nếu Cài đặt dùng ngôn ngữ khác và công tắc không có resource ID quen thuộc, bạn cần tự bật.
- **Shizuku có thể bị dừng sau khi đổi chức năng USB**, nếu nó được khởi động qua ADB. Khi đó bạn cần khởi động lại Shizuku. Ứng dụng tự chuyển sang phương thức khác trong lúc chờ.
- **Máy tính phải hỗ trợ RNDIS hoặc NCM.** Windows và Linux thường có sẵn. macOS không hỗ trợ sẵn RNDIS.
- **Không kiểm tra mạng ở phía máy tính.** Ứng dụng chỉ biết điện thoại đang chia sẻ, không biết máy tính đã dùng được Internet chưa.
- **Nhà mạng có thể giới hạn** việc chia sẻ dữ liệu di động.
