# Báo cáo kiểm thử — phiên bản 1.0.1

Ngày: 25/12/2026. **Chưa thử trên máy OPPO hay máy tính thật.** Toàn bộ 35 tình huống trên thiết bị thật là `NOT_EXECUTED`. Tỷ lệ thành công của lần kết nối đầu trên máy thật: **chưa có số liệu**.

## Tổng hợp

| Hạng mục | 1.0.0 | 1.0.1 |
|---|---|---|
| Test JVM | 47/47 | 80/80 |
| Lint | 0 lỗi | 0 lỗi, 17 cảnh báo (chủ yếu về phiên bản thư viện) |
| Build debug và release | Đạt | Đạt |

## Đo trên emulator Android 17, dùng APK release

Nguồn USB được giả lập bằng `cmd battery`. Emulator không có cổng USB, nên không thử được `USB_STATE`, việc bật chia sẻ thật, hay Internet trên máy tính.

| Phép đo | 1.0.0 | 1.0.1 |
|---|---|---|
| Cắm nguồn USB nhưng không được hỏi | 3/11 | 0/16 |
| Cáp mới sau khi tiến trình chết, phiên cũ đã hỏi: có hỏi lại | 0/1 | 3/3 |
| Nhận `TETHER_STATE_CHANGED` từ dịch vụ tethering thật (bật điểm phát Wi-Fi) | Bị chặn | Nhận được |
| Crash | 0 | 0 |

Số lần đo nhỏ, chỉ đủ để so sánh hai bản, không phải tỷ lệ đáng tin cậy.

## 35 tình huống

"Emulator" là chạy APK release với nguồn USB giả lập. "JVM" là test với thành phần giả lập và thời gian ảo.

| Mã | Tình huống | Bằng chứng hiện có | Máy thật |
|---|---|---|---|
| TC-001 | Lần đầu sau khi mở ứng dụng | Emulator: có hỏi | NOT_EXECUTED |
| TC-002 | Lần đầu sau khi khởi động lại máy | Không | NOT_EXECUTED |
| TC-003 | Lần đầu sau khi tiến trình tạo lại | Emulator và JVM: đạt | NOT_EXECUTED |
| TC-004 | Ứng dụng chạy nền | Emulator: đạt | NOT_EXECUTED |
| TC-005 | Màn hình khóa | JVM: đạt | NOT_EXECUTED |
| TC-006 | Trợ năng đang khởi tạo | JVM: đạt | NOT_EXECUTED |
| TC-007 | Công tắc tạm thời mờ | JVM: đạt | NOT_EXECUTED |
| TC-008 | Chọn Có | Emulator: mở đúng trang, công tắc bị Android ẩn nên chờ người dùng | NOT_EXECUTED |
| TC-009 | Chọn Không | Emulator và JVM: đạt | NOT_EXECUTED |
| TC-010 | Nhấn Có nhiều lần | JVM: đạt | NOT_EXECUTED |
| TC-011 | Rút cáp khi đang bật | JVM: đạt | NOT_EXECUTED |
| TC-012 | Rút cáp khi chờ thử lại | JVM: đạt | NOT_EXECUTED |
| TC-013 | Rút cáp khi xác minh | Không có test riêng | NOT_EXECUTED |
| TC-014 | Rút, cắm nhanh | JVM: đạt | NOT_EXECUTED |
| TC-015 | Đổi chức năng USB tạm thời | JVM: đạt | NOT_EXECUTED |
| TC-016 | Đã bật chia sẻ từ trước | JVM: đạt | NOT_EXECUTED |
| TC-017 | Từ chối quyền trợ năng | JVM: đạt | NOT_EXECUTED |
| TC-018 | Trợ năng bị ngắt | Emulator (ngắt rồi nối lại) và JVM: đạt | NOT_EXECUTED |
| TC-019 | Từ chối thông báo | JVM: đạt | NOT_EXECUTED |
| TC-020 | ColorOS hạn chế chạy nền | Không | NOT_EXECUTED |
| TC-021 | Trang Cài đặt không hỗ trợ | JVM: đạt | NOT_EXECUTED |
| TC-022 | Cáp chỉ sạc | JVM (phân loại): đạt | NOT_EXECUTED |
| TC-023 | Bộ sạc tường | JVM (phân loại): đạt | NOT_EXECUTED |
| TC-024 | Máy tính nhận mạng chậm | JVM: đạt | NOT_EXECUTED |
| TC-025 | Điện thoại không có Internet | Không | NOT_EXECUTED |
| TC-026 | Hết lượt thử lại | JVM: đạt | NOT_EXECUTED |
| TC-027 | Người dùng hủy | Emulator và JVM: đạt | NOT_EXECUTED |
| TC-028 | Tự đổi trạng thái chia sẻ | JVM: đạt | NOT_EXECUTED |
| TC-029 | Nâng cấp 1.0.0 lên 1.0.1 | Emulator: đạt, không cần gỡ | NOT_EXECUTED |
| TC-030 | Cài đặt sau nâng cấp | Emulator: giữ theo dõi, tùy chọn hỏi khi có nguồn và lịch sử | NOT_EXECUTED |
| TC-031 | Cập nhật OTA | UNSUPPORTED: 1.0.0 không có chức năng này | UNSUPPORTED |
| TC-032 | Chữ ký tương thích | Đạt, cùng chứng thư | NOT_EXECUTED |
| TC-033 | 30 lần kết nối đầu | Không | NOT_EXECUTED |
| TC-034 | Chia sẻ liên tục 60 phút | Không | NOT_EXECUTED |
| TC-035 | Không tự bật sau khi hủy | JVM: đạt | NOT_EXECUTED |

## Lỗi phát hiện trong lúc kiểm thử 1.0.1

Màn hình Chẩn đoán của bản release hiện tên lớp đã bị rút gọn. Đã sửa, nhưng chưa xem lại màn hình này trên bản cuối.
