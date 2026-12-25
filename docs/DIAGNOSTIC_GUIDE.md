# Thu nhật ký chẩn đoán

1. Mở **Cài đặt → Chẩn đoán**, bật **Ghi nhật ký chi tiết**.
2. Khởi động lại điện thoại, chờ 1 phút, rồi cắm vào máy tính. Làm như bình thường.
3. Nếu lỗi, chờ 20 giây, **chưa rút cáp**. Mở Chẩn đoán và nhấn **Sao chép báo cáo**, lưu lại.
4. Rút ra, cắm lại, rồi sao chép báo cáo lần nữa.

Gửi cả hai báo cáo để so sánh. Báo cáo có tên máy, phiên bản Android và sự kiện USB. Nó không chứa nội dung màn hình, số sê-ri hay thông tin cá nhân, và không tự gửi đi đâu.

## Đọc nhật ký

Mỗi dòng: `mili-giây s<phiên> r<yêu cầu> SỰ_KIỆN chi tiết`. Thời gian tính từ lúc máy khởi động.

| Dấu hiệu | Ý nghĩa |
|---|---|
| Không có `PROMPT_SHOWN` sau khi cắm | Không phát hiện được máy tính |
| `dataConnected=true, configured=false` kéo dài | Máy tính chưa cài xong trình điều khiển |
| `PROCESS_STARTED` ngay trước khi cắm | ColorOS đã dừng ứng dụng |
| `STEP RETRY_WAIT` | Lỗi tạm thời, đang thử lại |
| `OPERATION_FINISHED` | Thời gian, số lần thử và kết quả |

Nhật ký giữ tối đa 400 dòng. Tắt ghi chi tiết sẽ xóa tệp đã lưu. Với ADB: `adb logcat -s UsbSmartConnect`.
