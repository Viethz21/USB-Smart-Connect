# Hướng dẫn cấp quyền

| Quyền | Dùng để | Bắt buộc |
|---|---|---|
| Thông báo | Hỏi khi cắm cáp và báo kết quả | Có, với chế độ hỏi |
| Dịch vụ trợ năng | Bật công tắc chia sẻ USB giúp bạn | Không. Nếu tắt, bạn tự bật trên trang được mở sẵn |
| Hoạt động nền, tối ưu hóa pin, tự khởi động | Phát hiện cáp khi ứng dụng không mở | Không, chỉ khi ColorOS dừng ứng dụng |
| Shizuku | Bật chia sẻ mà không mở Cài đặt | Không |

Các quyền được cấp sẵn khi cài: chạy dịch vụ nền, khởi động cùng máy, đọc trạng thái mạng. Ứng dụng **không có quyền Internet**, vị trí, danh bạ, camera hay micro.

## Dịch vụ trợ năng

- Chỉ hoạt động sau khi bạn chọn chia sẻ hoặc tắt chia sẻ, hoặc khi chế độ tự động do bạn bật bắt đầu chạy.
- Chỉ đọc trang của ứng dụng Cài đặt hệ thống, trong tối đa 15 giây mỗi lần.
- Chỉ nhấn công tắc chia sẻ USB (tối đa 3 lần thử) và mục menu dẫn tới nó, có thể cuộn trang và quay lại.
- Không lưu nội dung màn hình.
- Trên một số máy từ Android 14, Android ẩn công tắc USB với dịch vụ này. Khi đó bạn tự gạt công tắc trên trang được mở sẵn.

## Cài đặt bị hạn chế (Android 13 trở lên)

Android có thể chặn dịch vụ trợ năng của ứng dụng cài từ tệp APK:

1. Thử bật dịch vụ một lần để hệ thống hiện thông báo từ chối.
2. Mở Thông tin ứng dụng của USB Smart Connect.
3. Nhấn menu ở góc trên và chọn **Cho phép cài đặt bị hạn chế**.
4. Quay lại bật dịch vụ trợ năng.

## Shizuku (tùy chọn)

1. Cài và khởi động Shizuku theo [hướng dẫn chính thức](https://shizuku.rikka.app/guide/setup/). Trên ColorOS, hướng dẫn này yêu cầu tắt "Giám sát quyền" trong Tùy chọn nhà phát triển.
2. Mở USB Smart Connect → Quyền → Shizuku → **Cấp quyền**.
