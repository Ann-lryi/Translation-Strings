# Dịch Tài Nguyên APK (ApkTranslator)

Ứng dụng Android **dịch các tệp tài nguyên (`strings.xml`, `arrays`, `plurals`...) của APK sang tiếng Việt** bằng AI chạy **ngay trên máy** (ML Kit On-Device Translation của Google).

- **Miễn phí 100%** — không cần API key, không tốn tiền.
- **Dịch offline** — chỉ cần mạng **một lần duy nhất** để tải mô hình (~30MB/ngôn ngữ), sau đó dịch không cần mạng, nhanh và ổn định.
- **An toàn aapt** — ứng dụng chỉ thay phần văn bản cần dịch, mọi ký tự kỹ thuật được giữ nguyên tuyệt đối, đảm bảo **đóng gói APK không lỗi**.

---

## 1. Vì sao app này dịch xong luôn build được APK? (bài học từ bản dịch Douyin)

Quy trình bên trong ứng dụng là chính quy trình đã kiểm chứng trên bản dịch thực tế:

| Quy tắc | Cách app xử lý |
| --- | --- |
| Tham chiếu `@string/...`, `@android:string/...` | Đánh dấu là token, giữ nguyên từng byte, không đưa qua bộ dịch |
| Placeholder `%1$s`, `%2$d`, `%s`, `%d`... | Tách ra thành token, dịch phần văn bản xung quanh rồi ghép lại đúng thứ tự |
| Nhiều placeholder không có số (`%s ... %d`) | Tự chuyển sang dạng định vị `%1$s ... %2$d` (aapt bắt buộc) |
| Dấu nháy đơn/kép `'` `"` | Tự escape thành `\'`, `\"` (giữ các ký tự đã escape sẵn) |
| Ký tự `%` đơn lẻ (vd: `50% off`) | Tự chuyển thành `%%` để không làm sập `String.format` khi chạy app |
| Tag `<xliff:g>`, `<b>`, entity `&amp;`... | Giữ nguyên tuyệt đối |
| Escape `\n`, `\t`, `\\`, `\uXXXX` | Giữ nguyên; gạch chéo lạ được nhân đôi an toàn |
| `translatable="false"` | Bỏ qua, giữ nguyên văn gốc |
| Chuỗi đã là tiếng Việt / chỉ có số, URL, ký hiệu | Bỏ qua, không dịch |
| Cấu trúc tệp XML | Chỉ "vá" đúng phần thân thẻ cần dịch — comment, thứ tự thuộc tính, dòng trống... giữ nguyên như gốc |

Ngoài ra, tiến độ được **lưu tự động** với **hash của chuỗi gốc**: tệp gốc thay đổi thì chuỗi đó tự được dịch lại, không sợ dịch "lệch" dữ liệu cũ.

---

## 2. Build APK — 2 cách

### Cách A: Dùng GitHub Actions (KHÔNG cần máy tính, không cần Android Studio)

Repo này đã kèm sẵn workflow `.github/workflows/build-apk.yml`:

1. Mỗi lần push code lên branch `main` (hoặc vào tab **Actions** → **Build APK** → **Run workflow**) là build tự chạy.
2. Đợi 3–6 phút, lần chạy chuyển sang dấu ✓ màu xanh là xong.
3. APK nằm ở 2 nơi:
   - Tab **Releases** → bản phát hành mới nhất → tải tệp `app-debug.apk` (cách dễ nhất, không cần đăng nhập);
   - Tab **Actions** → lần chạy vừa xong → mục **Artifacts** → `ApkTranslator-debug-apk`.
4. Copy APK vào điện thoại, cài đặt như bình thường.

### Cách B: Dùng Android Studio

1. Cài [Android Studio](https://developer.android.com/studio) (bản mới nhất).
2. **Open** thư mục dự án này → đợi Gradle sync (lần đầu tự tải Gradle 8.7 + các thư viện, cần mạng).
3. Menu **Build → Build Bundle(s)/APK(s) → Build APK(s)**.
4. Nhấn link **locate** trong thông báo để lấy `app-debug.apk`.

> Yêu cầu chung: máy 4GB RAM trở lên, JDK 17 (Android Studio tự chuẩn bị).
>
> Lưu ý: repo không kèm `gradle-wrapper.jar` (file nhị phân) — GitHub Actions tự cài Gradle 8.7 qua `gradle/actions/setup-gradle`. Khi build local bằng dòng lệnh, hãy chạy `gradle wrapper` một lần để tạo lại wrapper; Android Studio thiếu wrapper sẽ tự đề xuất dùng bản Gradle của nó.

---

## 3. Hướng dẫn sử dụng (quy trình với MT Manager)

1. **Giải nén APK** bằng MT Manager (hoặc apktool) → nhận thư mục `res/`.
2. Copy thư mục `res/values/` (chứa `strings.xml`, `arrays.xml`...) ra bộ nhớ máy, ví dụ `/sdcard/Download/values/`.
3. Mở app **Dịch Tài Nguyên APK** → bấm **"Chọn thư mục values/"** → chọn thư mục đó.
   - App liệt kê các tệp XML và số chuỗi cần dịch của từng tệp.
4. Chọn **ngôn ngữ nguồn** (thường là Tiếng Anh; tài nguyên decompile từ app Trung Quốc thì chọn Tiếng Trung).
5. Bấm **"Bắt đầu dịch"**:
   - Lần đầu: app tải mô hình nguồn + mô hình tiếng Việt (~60MB, cần mạng, chỉ 1 lần).
   - Sau đó dịch offline, hiển thị tiến độ theo phút, tốc độ, thời gian còn lại.
   - Có thể **Tạm dừng** / **Dừng lại** bất cứ lúc nào — tiến độ tự lưu.
   - Thoát app, tắt máy... lần sau mở lại bấm **"Tiếp tục"** là dịch tiếp phần còn lại.
6. Khi xong, bấm **"Xuất thư mục values-vi/"** → chọn thư mục cha (ví dụ `/sdcard/Download/`) → app tạo `values-vi/` chứa các tệp đã dịch.
7. Dùng MT Manager **copy `values-vi/` vào `res/`** trong APK, đổi tên trong `resources.arsc` nếu cần, rồi đóng gói lại.

> Mẹo: nếu chỉ dịch `strings.xml` của một ngôn ngữ có sẵn (vd `values-en/`), cứ chọn đúng thư mục đó — app tự nhận mọi tệp `.xml` có chứa `<string>` / `<string-array>` / `<plurals>`.

---

## 4. Tính năng

- **Từ điển UI chuẩn (mới v1.2.0)**: hơn 300 nhãn giao diện phổ biến ("Settings", "Followers", "Are you sure?"...) được trả bằng cách diễn đạt chuẩn đang dùng trong app Android tiếng Việt — dịch ra không còn kiểu "máy móc".
- **Tự nhiên hóa kết quả dịch (mới v1.2.0)**: giữ lại đúng dấu câu cuối (… ! ? :), dọn khoảng trắng thừa, chuẩn hóa "xoá" → "xóa", sửa thuật ngữ dịch sai phổ biến (settings/storage/network/search/privacy), và soi chiếu kiểu viết hoa của bản gốc (nguồn thường → dịch thường, nguồn IN HOA → IN HOA).
- **Dịch đúng cụm có dấu nháy (mới v1.2.0)**: `don\'t`, `you\'re` không còn bị tách đôi gây dịch lệch; emoji được giữ nguyên 100%.
- **Dịch tiếp (resume)**: tiến độ lưu vào `progress.jsonl` trong bộ nhớ app, theo dõi hash từng chuỗi gốc.
- **Tạm dừng / tiếp tục / dừng** — an toàn ở mọi thời điểm.
- **Xuất `values-vi/`**: ghi ra đúng chỗ bạn chọn qua SAF; nếu ROM chặn ghi thì tự fallback vào `Android/data/com.zai.apktranslator/files/values-vi/`.
- **Dịch lại toàn bộ** (checkbox): bỏ qua tiến độ cũ, dịch lại từ đầu.
- **Xóa tiến độ**: nút riêng, có xác nhận.
- Nhiều ngôn ngữ nguồn: Anh, Trung, Nhật, Hàn, Thái, Pháp, Đức, Tây Ban Nha, Nga, Indonesia, Bồ Đào Nha, Ý, Thổ Nhĩ Kỳ, Hindi.

## 5. Giới hạn & mẹo kiểm tra

- ML Kit là mô hình dịch "truyền thống" trên thiết bị: nhanh, miễn phí, nhưng **chất lượng thấp hơn AI LLM** — câu dài, câu slang, thuật ngữ game có thể chưa mượt. Nên mở lại `values-vi/strings.xml` soát vài chuỗi quan trọng (menu chính, nút bấm).
- Chuỗi chỉ là từ viết hoa ngắn (OK, APP, VIP...), có số (v1.2), URL, `@string/` sẽ được **giữ nguyên** — đó là chủ đích.
- Nếu một chuỗi nào đó báo lỗi khi build (hiếm), chạy lại app với checkbox "Dịch lại" hoặc xem chuỗi đó trong tệp gốc.
- File > 46.000 chuỗi dịch mất khoảng 15–45 phút tùy máy; có thể để máy chạy ngầm nhờ tính năng dịch tiếp.

## 6. Cấu trúc mã nguồn

```
app/src/main/java/com/zai/apktranslator/
├── MainActivity.kt              # Chọn thư mục, quét tệp, chọn ngôn ngữ nguồn
├── TranslationActivity.kt       # Dịch (2 luồng song song), pause/resume, xuất values-vi
├── core/
│   ├── ResourceModels.kt        # Mô hình dữ liệu (ResFile, TranslatableUnit)
│   ├── ResParser.kt             # Parser raw-text: tìm <string>/<item>/<plurals> + vị trí body
│   ├── AaptRules.kt             # PlaceholderProtector (tách token) + AaptSanitizer (escape aapt)
│   ├── ResScanner.kt            # Quét XML qua SAF
│   └── Exporter.kt              # Splice bản dịch vào raw text, ghi values-vi/
├── translate/
│   ├── MlKitTranslator.kt       # AI dịch offline (tải mô hình, translate)
│   ├── UiGlossary.kt            # Từ điển UI chuẩn ~300 nhãn + bộ tự nhiên hóa kết quả dịch
│   └── TranslationEngine.kt     # Pipeline dịch 1 chuỗi (token → từ điển → dịch → ghép → escape)
└── store/
    └── CheckpointStore.kt       # Lưu tiến độ (jsonl) — tính năng dịch tiếp
```

## 7. Giấy phép & ghi chú

- Dùng ML Kit Translation của Google theo điều khoản của Google Play Services.
- Mã nguồn dự án: có thể tự do chỉnh sửa, tái sử dụng cho mục đích cá nhân.
- Chỉ dịch tài nguyên APK mà bạn có quyền sử dụng.
