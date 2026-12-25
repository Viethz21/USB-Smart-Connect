# Báo cáo kiểm thử — phiên bản 1.0.2

Ngày: 26/12/2026. **Bản sửa chưa được thử trên máy OPPO hay máy tính thật.** Các tình huống khác xem [báo cáo 1.0.1](TEST_REPORT_V1.0.1.md).

| Hạng mục | Kết quả |
|---|---|
| Test JVM | 82/82 đạt |
| Lint | 0 lỗi |
| Cập nhật đè 1.0.1 (emulator Android 17) | Đạt, giữ cài đặt |
| Thời gian từ khi cắm đến khi hỏi, 3 lần | 5,6 đến 6,3 giây |
| Rút cáp trong lúc chờ | Không hỏi |
| Crash | 0 |

Emulator chỉ giả lập nguồn USB. Việc chờ máy tính thiết lập xong và chờ lại trước mỗi lần thử được kiểm chứng bằng test JVM.

## Cần thử trên máy OPPO

1. Cắm cáp, chờ câu hỏi rồi nhấn **Có, chia sẻ** ngay. Lặp lại 10 lần.
2. Nếu còn lỗi, gửi báo cáo theo [DIAGNOSTIC_GUIDE.md](DIAGNOSTIC_GUIDE.md) để chỉnh thời gian chờ.
