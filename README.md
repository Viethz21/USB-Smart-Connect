# USB Smart Connect

Ứng dụng Android giúp chia sẻ Internet từ điện thoại OPPO sang máy tính qua USB: cắm cáp, nhấn **Có**, ứng dụng bật USB Tethering có sẵn của Android. Trên một số máy từ Android 14, bạn cần gạt thêm công tắc trên trang được mở sẵn.

Không cần root, không có quyền Internet, không quảng cáo, không thu thập dữ liệu.

> Phiên bản 1.0.2 là bản thử nghiệm, chưa được kiểm chứng trên máy OPPO thật. Xem [thay đổi](CHANGELOG.md) và [báo cáo kiểm thử](docs/TEST_REPORT_V1.0.2.md).

**Tải về:** mở mục [Releases](../../releases), chọn phiên bản mới nhất rồi tải tệp `.apk`.

![Ảnh chụp trên emulator Android 14](docs/screenshots/tong-hop.png)

## Tài liệu

- [Cài đặt và xử lý lỗi](docs/INSTALLATION_GUIDE.md)
- [Thiết lập ColorOS](docs/COLOROS_SETUP_GUIDE.md)
- [Quyền](docs/PERMISSIONS_GUIDE.md)
- [Tính khả thi kỹ thuật](docs/TECHNICAL_FEASIBILITY.md)
- [Giới hạn đã biết](docs/KNOWN_LIMITATIONS.md)
- Kiểm thử: [1.0.2](docs/TEST_REPORT_V1.0.2.md), [1.0.1](docs/TEST_REPORT_V1.0.1.md), [hồi quy](docs/REGRESSION_TEST_REPORT.md), [kế hoạch trên máy thật](docs/TEST_PLAN_V1.0.1.md), [1.0.0](docs/TEST_REPORT.md)
- [Cập nhật phiên bản](docs/APK_UPDATE_GUIDE.md)
- [Thu nhật ký chẩn đoán](docs/DIAGNOSTIC_GUIDE.md)
- [Tương thích ColorOS](docs/COLOROS_COMPATIBILITY.md)
- Kỹ thuật: [nguyên nhân lỗi kết nối đầu](docs/ROOT_CAUSE_ANALYSIS.md), [máy trạng thái](docs/CONNECTION_STATE_MACHINE.md), [phát hiện USB](docs/USB_DETECTION.md), [thử lại](docs/RETRY_POLICY.md)
- Phát hành: [đánh số phiên bản](docs/VERSIONING.md), [danh sách kiểm tra](docs/RELEASE_CHECKLIST.md), [lộ trình](docs/ROADMAP.md)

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
