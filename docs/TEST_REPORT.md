# Báo cáo kiểm thử — phiên bản 1.0.0

Ngày: 24/12/2026.

**Chưa thử trên máy OPPO hay điện thoại thật nào.** Chưa có lần nào máy tính thực sự nhận Internet qua ứng dụng này, vì emulator không có cổng USB.

## Tổng hợp

| Hạng mục | Kết quả |
|---|---|
| Unit test và integration test (JVM) | 47/47 đạt |
| Android Lint | 0 lỗi, 17 cảnh báo (chủ yếu về phiên bản thư viện mới hơn) |
| Build debug | Đạt |
| Build release (R8) | Đạt. Bản ký chính thức đã cài và chạy được trên emulator Android 14 |
| Emulator Android 10 (AOSP) | Chạy được. Image này không có USB tethering nên chỉ thử được phát hiện USB và báo lỗi |
| Emulator Android 14 (AOSP) | Môi trường thử chính |
| Emulator Android 17 (Google Play) | Đã thử thiết lập, phát hiện nguồn USB và nhánh API của Android |

## Cách giả lập

Nguồn điện được đổi bằng `dumpsys battery`. Tín hiệu máy tính nhận diện (`USB_STATE`) và trạng thái chia sẻ (`TETHER_STATE_CHANGED`) được phát bằng `am broadcast` với quyền root của emulator. Phần xử lý trong ứng dụng là thật, còn phần cứng là giả lập.

## 20 tình huống yêu cầu

"Emulator" nghĩa là chạy ứng dụng thật với tín hiệu USB giả lập. "Mô phỏng" nghĩa là chỉ chạy trong test JVM.

| # | Tình huống | Mức kiểm chứng | Kết quả |
|---|---|---|---|
| 1 | Cắm laptop, chọn Có | Emulator, một phần | Mở đúng trang. Báo "đang chia sẻ" chỉ khi có tín hiệu xác nhận (giả lập). Chia sẻ mạng thật: **chưa thử** |
| 2 | Cắm laptop, chọn Không | Emulator | Đạt. Không mở Cài đặt, không hỏi lại |
| 3 | Cắm bộ sạc | Emulator | Đạt. Không hỏi. Bộ sạc thật: chưa thử |
| 4 | Rút rồi cắm lại | Emulator | Đạt. Hỏi lại một lần |
| 5 | Cắm, rút liên tục | Mô phỏng | Đạt. 3.000 chuỗi sự kiện ngẫu nhiên. Phần chờ ổn định tín hiệu chưa có test riêng |
| 6 | Đã bật chia sẻ từ trước | Mô phỏng | Đạt |
| 7 | Chạy nền | Emulator | Đạt |
| 8 | Màn hình tắt | Emulator | Đạt |
| 9 | Màn hình khóa bằng PIN | Emulator | Đạt sau khi sửa lỗi. Yêu cầu PIN trước, sau đó mới mở Cài đặt |
| 10 | Khởi động lại máy | Emulator | Đạt. Tự chạy mà không cần mở ứng dụng. ColorOS: chưa thử |
| 11 | Từ chối thông báo | Emulator | Đạt. Hiện "Thiếu quyền" |
| 12 | Trợ năng bị tắt | Emulator | Đạt. Mở trang Cài đặt |
| 13 | Không có Internet | Chưa thử | Có mã xử lý (thêm lưu ý vào thông báo) |
| 14 | Ô Cài đặt nhanh | Emulator | Đạt |
| 15 | ColorOS tiếng Việt | Mô phỏng | Nhận diện các nhãn đã cho. Giao diện ứng dụng tiếng Việt đã xem trên emulator. ColorOS: **chưa thử** |
| 16 | ColorOS tiếng Anh | Mô phỏng | Như trên. ColorOS: **chưa thử** |
| 17 | Shizuku không khả dụng | Emulator | Đạt. Tự chuyển sang phương thức khác |
| 18 | Đổi chế độ hoạt động | Mô phỏng | Đạt |
| 19 | Rút cáp khi đang hỏi | Emulator | Đạt. Thông báo tự đóng |
| 20 | Rút cáp khi đang bật | Mô phỏng | Đạt. Tác vụ bị hủy, kết quả muộn bị bỏ qua |

## Các phương thức bật chia sẻ

| Phương thức | Đã thấy gì |
|---|---|
| API của Android | Android 17: ứng dụng gọi `startTethering`, không thành công, rồi mở Cài đặt. Emulator không cho phân biệt lỗi do quyền hay do thiếu phần cứng |
| Shizuku 13.6.0 | Android 14: lệnh tới được hệ thống, `UsbDeviceManager` thử chuyển sang `rndis` và thất bại vì emulator không có phần cứng |
| Trợ năng | Android 14: bản chính thức không thấy công tắc do Android ẩn, nên giữ trang mở cho người dùng. Thao tác gạt công tắc chỉ được kiểm chứng bằng một bản chẩn đoán riêng, không phát hành. Bản đó gạt được công tắc và Cài đặt đã gọi `startTethering` |
| Mở Cài đặt | Đạt trên Android 14 và 17 |

## Lỗi tìm thấy và đã sửa khi kiểm thử

1. Vẫn hiện "đang chia sẻ" khi hệ thống không còn xác nhận.
2. Dịch vụ trợ năng đọc dữ liệu cũ của trang đang tải.
3. Công tắc bị Android 14 ẩn nhưng bị báo nhầm là "không tìm thấy".
4. Nhấn "Có" từ màn hình khóa bị báo "đang khóa" ngay sau khi nhập PIN.

Lỗi 1, 3 và 4 có test hồi quy.

## Cần thử trên máy OPPO

1. Cắm vào laptop: có thông báo không, sau bao lâu.
2. Nhấn Có với dịch vụ trợ năng bật: công tắc tự bật, hay phải tự gạt.
3. Laptop có vào được Internet không, với cả Wi-Fi và dữ liệu di động.
4. Bộ sạc thường và cáp chỉ sạc: không được hỏi.
5. Khóa máy 30 phút rồi cắm cáp.
6. Khởi động lại máy rồi cắm cáp mà không mở ứng dụng.

Khi gặp lỗi, mục **Lịch sử** ghi phương thức và mã lỗi kỹ thuật.
