# USB Smart Connect

Ứng dụng Android giúp chia sẻ Internet từ điện thoại OPPO sang máy tính qua USB: cắm cáp, nhấn **Có**, ứng dụng bật USB Tethering có sẵn của Android. Trên một số máy từ Android 14, bạn cần gạt thêm công tắc trên trang được mở sẵn.

Không cần root, không có quyền Internet, không quảng cáo, không thu thập dữ liệu.

> Phiên bản 1.0.0 chưa được thử trên máy OPPO thật. Xem [báo cáo kiểm thử](docs/TEST_REPORT.md).

**Tải về:** mở mục [Releases](../../releases/latest) và chọn `USB-Smart-Connect-v1.0.0.apk`.

![Ảnh chụp trên emulator Android 14](docs/screenshots/tong-hop.png)

## Tài liệu

- [Cài đặt và xử lý lỗi](docs/INSTALLATION_GUIDE.md)
- [Thiết lập ColorOS](docs/COLOROS_SETUP_GUIDE.md)
- [Quyền](docs/PERMISSIONS_GUIDE.md)
- [Tính khả thi kỹ thuật](docs/TECHNICAL_FEASIBILITY.md)
- [Giới hạn đã biết](docs/KNOWN_LIMITATIONS.md)
- [Báo cáo kiểm thử](docs/TEST_REPORT.md)

## Build

Cần JDK 17 trở lên và Android SDK 36.1. Trên Windows dùng `gradlew.bat` thay cho `./gradlew`.

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
./gradlew lintDebug
```

### Bản release

Tạo keystore của bạn, rồi tạo `keystore.properties` ở thư mục gốc. Cả hai đã nằm trong `.gitignore`.

```properties
storeFile=release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew assembleRelease
```

Không có tệp này, bản release vẫn build nhưng chưa ký nên không cài được.

## Kiến trúc

```text
broadcast hệ thống → UsbConnectionMonitor ─┐
thông báo, ô cài đặt nhanh, giao diện ─────┤→ ConnectionCoordinator → ConnectionStateMachine
                                           │        ↓ hiệu ứng
                                           └─ TetheringExecutor, AppNotifier, HistoryStore
```

- `domain/`: máy trạng thái và quy tắc thuần Kotlin, không phụ thuộc Android.
- `data/`: DataStore, lịch sử, theo dõi USB và bộ điều phối.
- `tethering/`: bốn phương thức điều khiển và phần xác minh.
- `service/`, `receiver/`, `notification/`: điểm tiếp xúc với hệ điều hành.
- `ui/`: Jetpack Compose, Material 3.

Mỗi lần cắm cáp có một mã phiên và mỗi yêu cầu có một mã riêng. Lựa chọn hoặc kết quả mang mã cũ bị bỏ qua, nên thao tác của lần cắm trước không ảnh hưởng lần hiện tại.
