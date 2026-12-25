# Kiểm thử hồi quy 1.0.1

| Chức năng của 1.0.0 | Kết quả |
|---|---|
| Phát hiện USB, hỏi Có/Không | Emulator: đạt |
| Tự động hóa bằng trợ năng | JVM: đạt. Emulator: mở đúng trang, công tắc bị Android ẩn |
| API của Android, Shizuku | Biên dịch đạt. Shizuku: NOT_EXECUTED |
| Mở trang Cài đặt dự phòng | JVM: đạt |
| Theo dõi chạy nền | Emulator: đạt, tự chạy lại sau khi cập nhật |
| Ô Cài đặt nhanh, khởi động cùng máy | NOT_EXECUTED (mã không đổi) |
| Ngôn ngữ | Emulator: đổi sang tiếng Việt đạt |
| Giao diện sáng/tối | NOT_EXECUTED (mã không đổi) |
| Lịch sử, tùy chọn sau nâng cấp | Emulator: đạt |
| Quyền riêng tư | Không thêm quyền mới, vẫn không có quyền Internet |
| Cập nhật OTA | UNSUPPORTED: không có trong 1.0.0 |

47 test của 1.0.0 vẫn đạt. Một số test được sửa theo giao diện lập trình mới, còn kỳ vọng về hành vi giữ nguyên.
