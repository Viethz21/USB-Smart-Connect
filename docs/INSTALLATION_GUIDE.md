# Hướng dẫn cài đặt

Yêu cầu: Android 10 trở lên, không cần root.

## Cài từ tệp APK

1. Chép `USB-Smart-Connect-v1.0.2.apk` vào điện thoại.
2. Mở tệp bằng ứng dụng Quản lý tệp.
3. Nếu được hỏi, cho phép Quản lý tệp cài ứng dụng từ nguồn này.
4. Nhấn **Cài đặt**, rồi mở **USB Smart Connect**.
5. Làm theo màn hình thiết lập và nhấn **Hoàn tất thiết lập**.

Play Protect có thể cảnh báo vì ứng dụng không đến từ Google Play và có dùng dịch vụ trợ năng. Chỉ tiếp tục nếu bạn nhận tệp từ nguồn mình tin tưởng.

## Cài bằng ADB

```bash
adb install -r USB-Smart-Connect-v1.0.2.apk
```

Nếu máy đang có bản debug, hãy gỡ bản đó trước. Hai bản dùng khóa ký khác nhau nên không cài đè được.

## Thử lần đầu

1. Mở khóa điện thoại và cắm vào máy tính bằng cáp có truyền dữ liệu.
2. Chờ khoảng 5 giây để kết nối ổn định. Khi có thông báo "Phát hiện kết nối USB", nhấn **Có, chia sẻ**.
3. Chờ thông báo kết quả. Máy tính có thể cần vài giây để nhận bộ điều hợp mạng.

## Thêm ô Cài đặt nhanh

Vuốt xuống hai lần, chọn chỉnh sửa, rồi kéo ô **Chia sẻ USB** vào bảng.

## Xử lý lỗi

| Hiện tượng | Cách xử lý |
|---|---|
| Cắm cáp nhưng không có thông báo | Kiểm tra "Theo dõi USB" và quyền Thông báo. Thử cáp khác. Sau đó bật "Hỏi khi phát hiện nguồn điện qua USB" |
| Không bật được dịch vụ trợ năng, công tắc bị mờ | Xem mục "Cài đặt bị hạn chế" trong [PERMISSIONS_GUIDE.md](PERMISSIONS_GUIDE.md) |
| "Phiên bản Android này không cho ứng dụng thấy công tắc" | Gạt công tắc trên trang vừa mở. Muốn bỏ bước này, dùng Shizuku |
| "Không tìm thấy công tắc" | Tự bật trên trang vừa mở. Ghi lại tên công tắc và phiên bản ColorOS để bổ sung |
| "Công tắc đang bị mờ" | Cáp chỉ sạc hoặc cổng USB có vấn đề. Đổi cáp, đổi cổng |
| Đã bật nhưng máy tính không có mạng | Kiểm tra điện thoại có Internet, tắt VPN, rút và cắm lại cáp. Trên Windows, xem Device Manager → Network adapters |
| Theo dõi tự dừng | Làm theo [COLOROS_SETUP_GUIDE.md](COLOROS_SETUP_GUIDE.md) |

## Gỡ cài đặt

Gỡ như ứng dụng thông thường. Cài đặt và lịch sử của ứng dụng sẽ bị xóa theo.
