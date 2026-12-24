# ROADMAP — Lộ trình học hỏi & phát triển ApkTranslator

> "Học hỏi từ các nhà phát triển đi trước và các app lớn" — văn bản này ghi
> lại cụ thể ApkTranslator học AI, học ở đâu, đã áp dụng những gì và sẽ áp
> dụng gì tiếp theo. Mọi mục trong lộ trình đều gắn với một tính năng thật
> của một công cụ được kiểm chứng thực tế, không mục nào là lý thuyết suông.

> ✅ **Trạng thái v2.1.1 (versionCode 14)**: phần "trình xem log terminal tối"
> bên dưới đã phát hành — LogFormat.kt (lõi thuần Kotlin) + LogFormatTest
> (8 test JVM) + LogViewer.kt (nền tối, tô màu theo mức, chip lọc, thống kê).

## 1. Các nguồn cảm hứng chính

| Nguồn | Lĩnh vực | Bài học cụ thể cho ApkTranslator |
| --- | --- | --- |
| [MT Manager](https://www.mt-manager.cn/features.php) (bin.mt.plus) | APK reverse / dịch app | Chế độ **dịch (translation mode)**: xem chuỗi dạng cặp key–value, sửa tại chỗ, test ngay; **Arsc Editor++**; ký **v1+v2**; **Apks/Xapk → Apk**; **so sánh (diff)** Dex/Arsc/text; plugin **tự định nghĩa máy dịch (translation engine)** |
| [OpenManager](https://github.com/muhammadsyr/OManager) (mã nguồn mở, "bản thay thế MT Manager") | UI/UX + kiến trúc | Giao diện **hai bảng (dual-pane)**; tích hợp **JADX**, trình soạn **HEX** ảo hóa; **AntiSplit** gộp split APK; thiết kế UI hiện đại, 100% miễn phí |
| [jadx](https://github.com/skylot/jadx) | Chất lượng công cụ mã nguồn mở | Kết quả ra sạch, dễ đọc là thước đo số 1; tìm kiếm & tham chiếu chéo toàn project |
| [APKTool](https://github.com/iBotPeaches/ApkTool) / Apktool M | Giải mã ↔ biên dịch lại | Vòng khép kín **giải mã → sửa → đóng gói lại → ký**; chuẩn phân giải tài nguyên |
| ML Kit On-Device Translation | Dịch AI không cần mạng | ApkTranslator đã dùng từ sớm: miễn phí, không cần API key, dữ liệu không rời khỏi máy |

## 2. Đã áp dụng ngay (bản v2.1.1 — trình xem log)

Khi người dùng phản hồi *"app hiện tại lỗi rất nhiều, cần thêm trình ghi log"*, thay vì
chỉ thêm dòng `Log.d()`, ApkTranslator áp dụng cách làm của các công cụ đi trước:

1. **Lõi thuần Kotlin, tách khỏi framework** (nguyên tắc chung của jadx/APKTool:
   phần logic không phụ thuộc Android framework) — toàn bộ quy tắc phân tích
   dòng log, lọc, thống kê nằm ở `log/LogFormat.kt`, chạy được trên JVM,
   khóa bằng **8 unit test** (`LogFormatTest`).
2. **Ghi log bất đồng bộ một luồng + xoay vòng file** (kỹ thuật chuẩn của
   mọi trình ghi log máy chủ/desktop) — `log/AppLog.kt`: một luồng `applog`
   ghi tuần tự đúng thứ tự, file xoay vòng ~2.4MB, bắt crash toàn cục ghi
   đồng bộ trước khi chết.
3. **Trình xem log "terminal tối"** (học MT Manager: phân biệt mức độ bằng
   màu trên nền tối) — `log/LogViewer.kt`:
   - Bảng màu **GitHub Dark** (đã được hàng triệu người dùng kiểm chứng về
     độ đọc: I xám sáng / W vàng / E đỏ, stack xám nhạt);
   - **Thống kê ngay trên tiêu đề**: tổng dòng • cảnh báo • lỗi — mở lên
     biết ngay mức độ nghiêm trọng;
   - **3 chip lọc** "Tất cả / Cảnh báo + / Chỉ lỗi" — đúng nhịp chẩn đoán:
     liếc lỗi trước, đọc chi tiết sau;
   - Gửi log dạng văn bản qua ACTION_SEND (không cần FileProvider — mọi
     app nhắn tin/email đều nhận), xóa log sau khi xác nhận.

## 3. Lộ trình theo đợt

### Đợt 1 — Đóng khoảng trống thực dụng (ưu tiên cao, giá trị thấy ngay)

| # | Tính năng | Học từ | Vì sao ưu tiên |
| --- | --- | --- | --- |
| 1.1 | **Hỗ trợ split APK: .apks / .xapk / .apkm** — gộp thành APK phổ quát (universal) rồi dịch | AntiSplit của OpenManager; "Apks/Xapk → Apk" của MT Manager | Ứng dụng cài từ Google Play hiện nay phần lớn là gói chia tách — không hỗ trợ thì người dùng không có đầu vào để dịch. Đây là khoảng trống thực dụng lớn nhất |
| 1.2 | **Màn hình soát bản dịch (translation review)**: danh sách chuỗi quét được, dạng cặp gốc→dịch, sửa từng dòng / bỏ qua từng dòng trước khi ghi vào APK | Chế độ dịch của MT Manager | Máy dịch tự động không hoàn hảo 100% — cần chỗ để người dùng soát và sửa; qa-report.tsv đã có sẵn dữ liệu nền |
| 1.3 | **Nhập khóa ký tùy chỉnh** (.jks / .keystore) hoặc tạo khóa mới, hiện vân tay chữ ký SHA-256 | MT Manager: "khóa ký APK tùy chỉnh"; xác minh chữ ký v1+v2 | Hiện app chỉ dùng khóa nội bộ — chữ ký khác bản gốc khiến Android báo INSTALL_FAILED_UPDATE_INCOMPATIBLE, một trong những lỗi cài đặt hay gặp nhất |
| 1.4 | **Trình so sánh trước/sau khi dịch** của resources.arsc: xem dòng nào đã đổi, đổi từ gì thành gì | So sánh Arsc/so sánh văn bản của MT Manager | Kiểm chứng lại kết quả dịch trước khi đóng gói, giảm rủi ro "dịch xong hỏng app" |

### Đợt 2 — Chất lượng dịch & hiệu năng

| # | Tính năng | Học từ | Ghi chú kỹ thuật |
| --- | --- | --- | --- |
| 2.1 | **Bộ gợi ý cho người dùng (user glossary) + bộ ghi nhớ bản dịch (translation memory) cho APK** — dịch lại không phải dịch từ đầu | Cổng QA + bộ gợi ý của bản v1.7.0 (đã có cho chế độ thư mục); quy ước key–value của MT | Áp lại thiết kế `user_glossary.tsv` sẵn có vào dòng xử lý (pipeline) APK |
| 2.2 | **Dịch thêm theo config ngôn ngữ**: tạo các mục `values-vi-rVN/` thay vì chỉ config mặc định | APKTool: quản lý qualifier tài nguyên | Cần mở rộng appliers của ARSCLib sang config cụ thể |
| 2.3 | **Xử lý APK cỡ lớn (game 1GB+) theo khối**: báo tiến độ từng bước, hủy được giữa chừng, giữ tiến trình | Trình soạn HEX ảo hóa của OpenManager (đọc theo khối hàng đợi) | Mục tiêu: không treo UI, không tốn đột ngột (OOM spike) khi mở resources.arsc 200MB |
| 2.4 | **Báo cáo QA gọn hơn**: bảng lỗi nhóm theo dạng lỗi, bấm nhảy tới chuỗi tương ứng | jadx: cây kết quả tìm kiếm & tham chiếu chéo | Dữ liệu đã có ở qa-report.tsv, còn thiếu trình hiển thị |

### Đợt 3 — Kiến trúc dài hạn

| # | Định hướng | Học từ |
| --- | --- | --- |
| 3.1 | **Giao diện máy dịch cắm được (pluggable)**: tách `Translator` thành interface — ML Kit là một cài đặt, sau đó thêm máy dịch ngoài (plugin, API tự chọn) | Hệ thống plugin của MT Manager (plugin máy dịch tùy chỉnh) |
| 3.2 | **Chế độ CLI cho luồng xử lý APK** (chạy trong CI: quét → dịch → đóng gói → ký không cần UI) | APKTool (chỉ dòng lệnh, nhưng là nền của cả hệ sinh thái) |
| 3.3 | **Chủ đề tối sáng đồng bộ (Material 3)** cho toàn bộ app + hỗ trợ RTL | OpenManager: UI hiện đại; MT Manager: mật độ thông tin cao |
| 3.4 | **Kiến trúc chia lớp (module)**: `core` (logic thuần) / `apk` (ARSCLib+apksig) / `ui` — mỗi lớp có bộ test riêng | jadx, APKTool: lõi và giao diện tách bạch hoàn toàn |

## 4. Nguyên tắc kỹ thuật không thay đổi

Mọi tính năng mới phải tuân thủ các nguyên tắc đã giúp dự án giữ chất lượng:

1. **Lõi thuần Kotlin + unit test JVM khóa hành vi** — không hợp nhất (merge) tính năng nào mà chưa có test (bản v2.1.1 có 8 test mới cho LogFormat).
2. **Không thêm các thư viện giao diện bên ngoài** — UI tự viết bằng SDK chuẩn (chip lọc v2.1.1 dùng GradientDrawable, không cần thư viện ngoài).
3. **Không phụ thuộc Root/Shizuku** — chạy được trên mọi máy, giữ đúng nguyên tắc không cần quyền truy cập đặc biệt.
4. **Xử lý hoàn toàn cục bộ** — nội dung APK và nội dung dịch không rời khỏi máy (ML Kit chạy trên thiết bị).
5. **Mỗi bản sửa lỗi phải đi kèm một test chặn lại lỗi đó** — như cách các đợt hotfix v1.8.0/v2.0.0/v2.1.0 đã làm.

## 5. Tham khảo

- Trang tính năng MT Manager: https://www.mt-manager.cn/features.php
- Trang VIP của MT Manager (Arsc Editor++, Apks→Apk, so sánh Dex/Arsc, plugin): https://mt2.cn/vip
- OpenManager — trình quản lý song song & bộ công cụ đảo ngược mã nguồn mở: https://github.com/muhammadsyr/OManager
- jadx: https://github.com/skylot/jadx · APKTool: https://github.com/iBotPeaches/ApkTool
