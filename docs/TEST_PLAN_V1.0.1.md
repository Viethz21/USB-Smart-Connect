# Kế hoạch kiểm thử trên máy thật — 1.0.1

Danh sách 35 tình huống và kết quả ở [TEST_REPORT_V1.0.1.md](TEST_REPORT_V1.0.1.md).

**Ghi lại trước khi thử:** model, Android, ColorOS, hệ điều hành máy tính, loại cáp, các quyền đã cấp. Bật ghi nhật ký theo [DIAGNOSTIC_GUIDE.md](DIAGNOSTIC_GUIDE.md).

## Ưu tiên 1: lần kết nối đầu (TC-001 đến 003, TC-033)

Mỗi lượt bắt đầu khi đã rút cáp ít nhất 10 giây và chia sẻ USB đang tắt. Làm 30 lượt:

- 10 lượt sau khi khởi động lại điện thoại.
- 10 lượt sau khi vuốt đóng ứng dụng trong đa nhiệm.
- 10 lượt sau khi khóa máy ít nhất 10 phút.

Ghi: có hỏi không, thời gian đến khi hỏi, thời gian từ "Có" đến khi bật, có phải rút cáp không. Mục tiêu: ít nhất 29/30 thành công và không lần nào phải rút cáp do ứng dụng.

## Ưu tiên 2

- Hủy, chọn Không và rút cáp ở từng giai đoạn. Chia sẻ không được tự bật.
- Bộ sạc tường và cáp chỉ sạc. Không được hỏi.
- Chia sẻ liên tục 60 phút.
- Cập nhật từ 1.0.0 mà không gỡ.

## Kiểm tra trên Windows

1. Device Manager → Network adapters có mục *Remote NDIS* hoặc *UsbNcm*.
2. Chạy `ipconfig`: bộ điều hợp mới có địa chỉ IP.
3. Tắt Wi-Fi của máy tính rồi mở một trang web.

Bước 1 lỗi là vấn đề trình điều khiển hoặc cáp. Bước 1 và 2 đạt nhưng bước 3 lỗi là vấn đề Internet của điện thoại hoặc nhà mạng.
