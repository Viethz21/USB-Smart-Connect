# Tính khả thi kỹ thuật

## Kết luận

Ứng dụng thông thường **không thể tự bật USB Tethering bằng API công khai**. Cách khả thi không cần root là để người dùng cho phép một dịch vụ trợ năng bật công tắc trong Cài đặt. Shizuku là lựa chọn nâng cao. Mở đúng trang Cài đặt luôn là phương án dự phòng.

Kết quả sau khi nhấn "Có" tùy vào phiên bản Android và cách ColorOS dựng trang Cài đặt:

| Trường hợp | Sau khi nhấn "Có" |
|---|---|
| Shizuku đang chạy và máy hỗ trợ | Bật ngay, không mở Cài đặt |
| Dịch vụ trợ năng đọc được công tắc | Trang Cài đặt hiện ra trong giây lát, công tắc được bật |
| Android 14 trở lên và Cài đặt ẩn công tắc (đã gặp trên Android gốc) | Trang Cài đặt mở sẵn, bạn gạt công tắc một lần, ứng dụng tự xác nhận |

Điện thoại phải được mở khóa trong mọi trường hợp cần mở Cài đặt.

## Android 14 ẩn công tắc USB với dịch vụ trợ năng

Từ Android 14, một màn hình có thể đánh dấu mục nhạy cảm (`accessibilityDataSensitive`). Android không cho dịch vụ trợ năng thấy các mục này, trừ dịch vụ tự khai là công cụ hỗ trợ người khuyết tật (`isAccessibilityTool`).

Trên emulator Android 14 gốc, dòng "USB tethering" bị ẩn theo cách này. Thử nghiệm đối chứng: cùng một mã nguồn, bản thường không thấy dòng USB, còn bản thử có `isAccessibilityTool="true"` thì thấy.

Ứng dụng **không** khai `isAccessibilityTool`, vì đó là khai báo sai và nhằm vượt một lớp bảo vệ có chủ đích. [Google cho biết](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html) ứng dụng khai sai sẽ bị Google Play từ chối và bị Play Protect chặn. Khi gặp trường hợp này, ứng dụng giữ trang mở, báo người dùng gạt công tắc và theo dõi kết quả.

ColorOS dùng trang Cài đặt riêng nên có thể ẩn hoặc không ẩn. Điều này chỉ biết được khi thử trên máy thật.

## Cơ sở kết luận

| Nội dung | Kết quả | Nguồn |
|---|---|---|
| `TETHER_PRIVILEGED` | Mức bảo vệ `signature\|privileged`, người dùng không thể cấp cho ứng dụng cài ngoài | Đọc bằng `pm list permissions` trên emulator Android 17 (API 37) |
| `TetheringManager` | Có trong SDK công khai từ API 36, nhưng SDK chỉ công bố hằng số `TETHERING_WIFI`, không có loại USB | Đọc stub của SDK 36.1 |
| `WRITE_SETTINGS` | AOSP đã bỏ quyền này khỏi điều kiện gọi API tethering | [Thay đổi trong mô-đun Connectivity](https://gerrit.omnirom.org/plugins/gitiles/android_packages_modules_Connectivity/+/2782b3bddf2d6a125b685c9919ab82e36d00d15a%5E%21/Tethering) |
| `MODIFY_PHONE_STATE` | Quyền hệ thống, ứng dụng cài ngoài không được cấp | Tài liệu Android |
| Quyền của shell (Shizuku) | Tiến trình shell có `MANAGE_USB` và `TETHER_PRIVILEGED` | Đọc bằng `dumpsys package com.android.shell` trên emulator Android 17 |
| Trang chia sẻ kết nối | `android.settings.TETHER_SETTINGS` mở `Settings$TetherSettingsActivity` | Kiểm tra trên emulator Android 17 |

Ứng dụng không khai báo `TETHER_PRIVILEGED`, `MODIFY_PHONE_STATE` hay `WRITE_SETTINGS`, vì khai báo cũng không có tác dụng.

## Bốn phương thức

Chế độ "Tự động chọn" thử lần lượt:

1. **API của Android** (Android 16 trở lên). Gọi `TetheringManager` với loại USB. Trên emulator Android 17, lời gọi này không thành công. Ứng dụng ghi nhớ việc bị từ chối lâu dài cho đến khi tiến trình khởi động lại, rồi chuyển sang phương thức kế tiếp. Giá trị `1` của loại USB không nằm trong SDK công khai. Đây chỉ là tham số, không phải truy cập API ẩn.
2. **Shizuku**, nếu đang chạy và đã được cấp quyền. Chạy `svc usb setFunctions rndis`, nếu cổng USB không đổi thì thử `ncm`. Cách này chọn chức năng mạng của cổng USB, việc hệ thống có bắt đầu chia sẻ theo sau hay không cần được xác minh trên từng máy. Đổi chức năng USB có thể làm dừng Shizuku khởi động qua ADB (đã gặp trên emulator).
3. **Trợ năng**, nếu đã bật. Mở trang chia sẻ kết nối, tìm công tắc theo resource ID, nhãn và cấu trúc, nhấn tối đa một lần cho mỗi lần thử ([chính sách thử lại](RETRY_POLICY.md)). Không dùng tọa độ màn hình.
4. **Mở trang Cài đặt** để người dùng tự bật.

## Phát hiện USB

| Tín hiệu | Ý nghĩa |
|---|---|
| `USB_STATE` với `connected=true` | Máy tính đã nhận diện điện thoại. Đây là căn cứ duy nhất để coi là "đã nối máy tính" |
| `BATTERY_PLUGGED_USB` nhưng không có dữ liệu | Có thể là bộ sạc, cáp chỉ sạc, hoặc máy tính chưa nhận. Mặc định không hỏi |
| Nguồn AC | Bộ sạc |

- `USB_STATE` do hệ thống phát nhưng không thuộc SDK công khai. Nếu máy không phát, trạng thái là "chưa xác nhận" và có thể dùng tùy chọn "Hỏi khi phát hiện nguồn điện qua USB".
- `UsbManager.ACTION_USB_DEVICE_ATTACHED` không được dùng, vì nó báo thiết bị cắm **vào** điện thoại (OTG), không phải điện thoại cắm vào máy tính.
- Tín hiệu được chờ ổn định 0,4 giây (máy tính), 1 giây (rút cáp) hoặc 3 giây (chỉ có nguồn) để lọc nhiễu.

## Xác minh kết quả

Ứng dụng chỉ báo thành công khi hệ thống liệt kê một giao diện USB đang được chia sẻ (`rndis*`, `usb*`, `ncm*`). Nếu hệ thống không cho biết gì, trạng thái của chính công tắc trong Cài đặt được dùng thay thế. Mọi trường hợp khác hiển thị "Chưa xác minh".

## Chạy nền

- Android 8 trở lên không gửi các tín hiệu cần thiết cho receiver khai báo trong manifest, nên cần foreground service.
- Không loại foreground service nào mô tả đúng việc này. Ứng dụng dùng `specialUse` kèm lý do thay vì khai sai `connectedDevice`.
- Android 12 trở lên cấm mở màn hình từ receiver của thông báo. Nút "Có" vì vậy mở một activity trong suốt, từ đó mới mở Cài đặt.

## Cần xác minh trên máy OPPO

- Công tắc USB có bị ẩn với dịch vụ trợ năng không (Android 14 trở lên).
- Tên trang và nhãn công tắc trên từng phiên bản ColorOS.
- `USB_STATE` và danh sách giao diện chia sẻ có được phát đầy đủ không.
- `svc usb setFunctions` có thực sự bắt đầu chia sẻ mạng không.
- Trang "Tự khởi động" có mở trực tiếp được không.
