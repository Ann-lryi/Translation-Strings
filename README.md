# Dịch Tài Nguyên APK (ApkTranslator)

Ứng dụng Android **dịch các tệp tài nguyên (`strings.xml`, `arrays`, `plurals`...) của APK sang tiếng Việt** bằng AI chạy **ngay trên máy** (ML Kit On-Device Translation của Google).

- **Miễn phí 100%** — không cần API key, không tốn tiền.
- **Dịch offline** — chỉ cần mạng **một lần duy nhất** để tải mô hình (~30MB/ngôn ngữ), sau đó dịch không cần mạng, nhanh và ổn định.
- **An toàn aapt** — ứng dụng chỉ thay phần văn bản cần dịch, mọi ký tự kỹ thuật được giữ nguyên tuyệt đối, đảm bảo **đóng gói APK không lỗi**.
- **Cổng QA tự động (mới v1.6.0)** — hơn 25 bất biến kỹ thuật được kiểm tra trên từng bản dịch trước khi xuất; bản dịch vi phạm bất biến bị giữ nguyên bản gốc thay vì phá tệp.
- **An toàn đóng gói (mới v1.8.0)** — tự nhận diện quy ước escape của từng tệp (aapt/apktool hay xuất thô NP Manager) để bản dịch đúng quy ước, cộng **cổng OutputGuard** chặn mọi chuỗi phá tệp ngay lúc xuất: chuỗi lỗi tự về bản gốc, tệp không bao giờ hỏng khi đóng gói lại.
- **Dịch nguyên cả câu bằng mặt nạ (mới v1.6.0)** — placeholder/thẻ/entity bị đậy bằng mặt nạ có số thứ tự, máy dịch nhìn thấy nguyên câu hoàn chỉnh nên dịch đúng ngữ cảnh ("Page %d of %d" không còn bị cắt thành từng mảnh).
- **Chuỗi nhà cung cấp 5 lớp + AI online (mới v2.4.0)** — bộ nhớ dịch → so khớp mờ → ML Kit → Lingva (online miễn phí) → AI OpenAI-compatible (OpenAI/Gemini/DeepSeek/Groq/OpenRouter/Ollama) — cấu hình trong app, không cấu hình gì vẫn dịch offline như cũ.
- **Tự kiểm tra bản cập nhật (mới v2.5.0)** — nút trong "Cài đặt backend dịch" hỏi GitHub Releases: có bản mới thì dialog kèm ghi chú + link tải APK; lỗi mạng tạm thời (429/5xx/timeout) tự thử lại với backoff luỹ thừa; toolchain Kotlin 2.2.21 + OkHttp 5.5.1 + Dependabot.
- **Gom batch AI + xuất/nhập TM + Material You (mới v2.6.0)** — các chuỗi sạch gói thành mảng JSON gửi MỘT request AI (giảm 10-50 lần số request); xuất/nhập bộ nhớ dịch TMX/CSV (chuẩn CAT + bảng tính); màu động theo wallpaper Android 12+.
- **AI trên thiết bị (Gemma 3) + Android 15 + Hilt DI (mới v3.0.0)** — nguồn dịch LLM chạy **NGUYÊN TRONG MÁY** (Google AI Edge, mô hình `.task` ~530MB tải một lần — không cần mạng, không cần key, không gửi dữ liệu đi), đứng **TRƯỚC các nguồn online** trong chuỗi dịch 6 lớp; bể engine refcount cho 6 worker dùng chung 1 mô hình; **targetSdk 35 (Android 15)** xử lý edge-to-edge chuẩn tập trung một chỗ; **Hilt DI (Dagger 2.57.2)** singleton.

---

## 1. Vì sao app này dịch xong luôn build được APK? (bài học từ bản dịch Douyin)

Quy trình bên trong ứng dụng là chính quy trình đã kiểm chứng trên bản dịch thực tế:

| Quy tắc | Cách app xử lý |
| --- | --- |
| Tham chiếu `@string/...`, `@android:string/...` | Đánh dấu là token, giữ nguyên từng byte, không đưa qua bộ dịch |
| Placeholder `%1$s`, `%2$d`, `%s`, `%d`... | Đậy bằng mặt nạ `{0}`/`[#1]`, dịch nguyên câu rồi khôi phục đúng vị trí — sai placeholder thì tự kiểm tra và từ chối |
| Nhiều placeholder không có số (`%s ... %d`) | Tự chuyển sang dạng định vị `%1$s ... %2$d` (aapt bắt buộc) trên toàn bộ chuỗi |
| Dấu nháy đơn/kép `'` `"` | Tự escape thành `\'`, `\"` (giữ các ký tự đã escape sẵn; chuỗi bọc nháy giữ nguyên nháy bọc) |
| Quy ước escape của tệp (mới v1.8.0) | Tự nhận diện: tệp dùng escape kiểu aapt/apktool thì escape `\'`, `\"`; tệp xuất thô từ arsc (NP Manager) thì **giữ dấu nháy raw** — không thêm 1 backslash nào vào bản dịch |
| Ký tự `%` đơn lẻ (vd: `50% off`) | Chỉ nhân đôi thành `%%` khi chuỗi **thực sự** là chuỗi định dạng — không làm "50% off" hiện thành "50%% off" |
| Tag `<xliff:g>`, `<b>`, entity `&amp;`, CDATA | Giữ nguyên tuyệt đối; nội dung trong CDATA không bị escape `&`/`<` |
| Escape `\n`, `\t`, `\\`, `\uXXXX` | Giữ nguyên; gạch chéo lạ được nhân đôi an toàn |
| `translatable="false"` | Bỏ qua, giữ nguyên văn gốc |
| Chuỗi đã là tiếng Việt / chỉ có số, URL, ký hiệu | Bỏ qua, không dịch |
| Cấu trúc tệp XML | Chỉ "vá" đúng phần thân thẻ cần dịch — comment, thứ tự thuộc tính, dòng trống... giữ nguyên như gốc |

Ngoài ra, tiến độ được **lưu tự động với hash của chuỗi gốc**: tệp gốc thay đổi thì chuỗi đó tự được dịch lại, không sợ dịch "lệch" dữ liệu cũ. Kèm thêm **phiên bản pipeline** trong khóa tiến độ: khi thuật toán dịch thay đổi lớn (v1.6.0 → v3), kết quả của pipeline cũ không bị tái sử dụng nhầm.

## 2. Pipeline dịch một chuỗi (kiến trúc v1.8.0)

```
<body>
 1. PlaceholderProtector  — tách token: placeholder, xliff/thẻ, entity (cả chuỗi
                            kép &amp;amp;), CDATA, \uXXXX, @string/, URL, email,
                            {tu_khoa}, xuống dòng RAW, emoji  (giữ nguyên 100%)
 2. QuoteWrapper          — chuỗi bọc "...": dịch phần trong, giữ nháy bọc
 3. Thứ tự ưu tiên tra cứu:
      từ điển người dùng (user_glossary.tsv)
    → Phrasebook nguyên khối (chỉ nguồn Trung)
    → UiGlossary 808 nhãn (chỉ nguồn Anh) + 280 nhãn Trung→Việt
    → Router Trung (mới v1.8.0): đoạn chữ Hán khi nguồn là ngôn ngữ khác
      → bộ dịch Trung→Việt riêng (T2S → từ điển → dịch → guard còn Hán)
    → ZhDictionary 1303 mục offline (chỉ nguồn Trung, khi ML Kit không được)
    → ML Kit On-Device (nguyên câu bằng mặt nạ, hỏng thì rơi về cắt đoạn;
      chuỗi >1500 ký tự được chia theo câu)
 4. VietnamesePolisher + UiGlossary.polish — làm mềm 2 lớp (thuật ngữ,
                            từ lặp, viết hoa, dấu câu, "xoá"→"xóa"...)
 5. AaptSanitizer + Spacing — escape ĐÚNG QUY ỚC TỆP (aapt: \', \"; plain:
                            giữ raw), thêm khoảng trắng quanh token với nguồn
                            không dấu cách (Trung/Nhật/Thái...)
 6. QaChecks + OutputGuard — hơn 25 bất biến; vi phạm ERROR → không xuất,
                            giữ bản gốc để tệp vẫn build được; WARN → ghi
                            vào qa-report.tsv để người dùng soát; lúc xuất
                            OutputGuard chặn nốt chuỗi phá tệp
```

Máy dịch được tách khỏi engine qua giao diện `TextTranslator` — toàn bộ logic trên **chạy được unit test trên JVM** (188 test) với bộ dịch giả lập; backend nào (ML Kit, LLM, mô hình cục bộ) cũng đi qua cùng lớp mặt nạ và cùng cổng QA.

**v2.4.0 — bên ngoài engine còn có CHUỖI NHÀ CUNG CẤP 5 LỚP** (học từ playtranslate), cấu hình được trong "Cài đặt backend dịch":

```
Bộ nhớ dịch (Room, trả NGAY bản dịch chuẩn)
→ So khớp mờ (Jaro-Winkler/Levenshtein ≥ 0.92, cùng hồ sơ placeholder/thẻ)
→ ML Kit on-device (offline, miễn phí)
→ Lingva — Google Translate proxy (online, miễn phí, không cần key)
→ AI OpenAI-compatible (OpenAI / Gemini / DeepSeek / Groq / OpenRouter / Ollama)
```

**v3.0.0 — CHUỖI DỊCH 6 LỚP, thêm nguồn AI TRÊN THIẾT BẠI (Google AI Edge, Gemma 3 1B)** — nhóm mới đứng ngay sau ML Kit, TRƯỚC các nguồn online (nguyên tắc offline-first; nguồn chỉ xuất hiện khi đã tải mô hình + bật trong Cài đặt + Android 12+):

```
Bộ nhớ dịch → So khớp mờ → ML Kit → **AI TRÊN THIẾT BẠI (Gemma 3 1B)** → Lingva → AI OpenAI-compatible
```

Nguồn online chỉ xuất hiện khi người dùng bật trong "Cài đặt backend dịch" — không cấu hình gì thì app vẫn dịch hoàn toàn offline như các phiên bản trước.

**v2.6.0 — GOM BATCH REQUEST AI (giảm 10-50 lần số request)**: các chuỗi "sạch" (không placeholder/thẻ/entity — những chuỗi pipeline gửi NGUYÊN VEN cho bộ dịch) được gom thành MỘT mảng JSON gửi một request thay vì từng chuỗi; kết quả ghi vào bộ nhớ dịch nên 6 worker lẻ phục vụ NGAY không gọi lại AI. Chuỗi có placeholder đi đường lẻ như cũ — an toàn tuyệt đối:

```
Quét lô chuỗi → lọc chuỗi sạch → mảng JSON ["Hello","Cancel",…] (1 request / 20 chuỗi)
→ phản hồi mảng JSON CÙNG THỨ TỰ → lệch kích thước = cả lô null mềm (không ghép lệch)
→ ghi bộ nhớ dịch → worker lẻ tra bộ nhớ trả NGAY (0 request AI thêm)
```

## 3. Build APK — 2 cách

### Cách A: Dùng GitHub Actions (KHÔNG cần máy tính, không cần Android Studio)

Repo này đã kèm sẵn workflow `.github/workflows/build-apk.yml`:

1. Mỗi lần push code lên branch `main` (hoặc vào tab **Actions** → **Build APK** → **Run workflow**) là build tự chạy.
2. Đợi 3–6 phút, lần chạy chuyển sang dấu ✓ màu xanh là xong.
3. APK nằm ở 2 nơi:
   - Tab **Releases** → bản phát hành mới nhất → tải tệp `app-debug.apk` (cách dễ nhất, không cần đăng nhập);
   - Tab **Actions** → lần chạy vừa xong → mục **Artifacts** → `ApkTranslator-debug-apk`.
4. Copy APK vào điện thoại, cài đặt như bình thường.

Trình tự trong CI (v1.8.0): **QA dữ liệu Python → 188 unit test JVM → mới đóng gói APK**. Test hỏng thì không build APK, không phát hành APK lỗi.

### Cách B: Dùng Android Studio

1. Cài [Android Studio](https://developer.android.com/studio) (bản mới nhất).
2. **Open** thư mục dự án này → đợi Gradle sync (lần đầu tự tải Gradle 8.7 + các thư viện, cần mạng).
3. Menu **Build → Build Bundle(s)/APK(s) → Build APK(s)**.
4. Nhấn link **locate** trong thông báo để lấy `app-debug.apk`.

> Yêu cầu chung: máy 4GB RAM trở lên, JDK 17 (Android Studio tự chuẩn bị).
>
> Lưu ý: repo không kèm `gradle-wrapper.jar` (file nhị phân) — GitHub Actions tự cài Gradle 8.7 qua `gradle/actions/setup-gradle`. Khi build local bằng dòng lệnh, hãy chạy `gradle wrapper` một lần để tạo lại wrapper; Android Studio thiếu wrapper sẽ tự đề xuất dùng bản Gradle của nó.

## 4. Hướng dẫn sử dụng (quy trình với MT Manager)

1. **Giải nén APK** bằng MT Manager (hoặc apktool) → nhận thư mục `res/`.
2. Copy thư mục `res/values/` (chứa `strings.xml`, `arrays.xml`...) ra bộ nhớ máy, ví dụ `/sdcard/Download/values/`.
3. Mở app **Dịch Tài Nguyên APK** → bấm **"Chọn thư mục values/"** → chọn thư mục đó.
   - App liệt kê các tệp XML và số chuỗi cần dịch của từng tệp, có thanh tiến độ từng tệp.
4. Chọn **ngôn ngữ nguồn** (thường là Tiếng Anh; tài nguyên decompile từ app Trung Quốc thì chọn Tiếng Trung).
5. Bấm **"Bắt đầu dịch"**:
   - Lần đầu: app tải mô hình nguồn + mô hình tiếng Việt (~60MB, cần mạng, chỉ 1 lần). Thiết bị thiếu Google Play Services cũng không sao — máy dịch lỗi thì tự rơi về **từ điển offline 1303 mục** cho tiếng Trung.
   - Tệp có chữ Hán thì app tự tải thêm mô hình Trung để dịch các chuỗi Trung còn sót.
   - Sau đó dịch offline, hiển thị tiến độ theo phút, tốc độ, thời gian còn lại.
   - Có thể **Tạm dừng** / **Dừng lại** bất cứ lúc nào — tiến độ tự lưu.
   - Thoát app, tắt máy... lần sau mở lại bấm **"Tiếp tục"** là dịch tiếp phần còn lại.
   - Xem **bản dịch gần đây** ngay trên màn hình: mỗi chuỗi dịch xong hiện ngay gốc → bản dịch.
6. Khi xong, bấm **"Xuất thư mục values-vi/"** → chọn thư mục cha (ví dụ `/sdcard/Download/`) → app tạo `values-vi/` chứa các tệp đã dịch (ghi đè đúng tệp cùng tên khi xuất lại, không sinh "strings (1).xml").
7. Kết thúc lượt dịch, app ghi **`qa-report.tsv`** (nếu có chuỗi cần soát) vào bộ nhớ riêng của app — mở bằng Excel/Google Sheets để soát các bản dịch bị cảnh báo.
8. Dùng MT Manager **copy `values-vi/` vào `res/`** trong APK, đổi tên trong `resources.arsc` nếu cần, rồi đóng gói lại.

> Mẹo: nếu chỉ dịch `strings.xml` của một ngôn ngữ có sẵn (vd `values-en/`), cứ chọn đúng thư mục đó — app tự nhận mọi tệp `.xml` có chứa `<string>` / `<string-array>` / `<plurals>`.

## 5. Từ điển thuật ngữ của bạn — `user_glossary.tsv`

(mới v1.7.0) Đặt tệp `user_glossary.tsv` **ngay trong thư mục bạn chọn** (cùng cấp với `strings.xml`) là app tự nạp. Mỗi dòng:

```
nguồn<TAB>bản_dịch[<TAB>cờ]
```

- Dòng trống và dòng bắt đầu bằng `#` được bỏ qua; dòng sai cú pháp không làm hỏng tệp — app ghi cảnh báo vào màn hình dịch để bạn sửa.
- Cờ (cách nhau bằng `;`):
  - `cs` — phân biệt hoa/thường;
  - `dnt` — do-not-translate: giữ nguyên thuật ngữ, không đưa qua máy dịch;
  - `name=<regex>` — chỉ áp dụng khi tên tài nguyên khớp regex (ví dụ `name=^btn_`).
- Thuật ngữ được ưu tiên cao nhất, trên cả từ điển UI và máy dịch; thuật ngữ nằm giữa câu được đậy bằng mặt nạ nên vị trí luôn đúng.

Ví dụ:

```
# comment
Facebook<TAB>Facebook<TAB>dnt
post<TAB>Đăng<TAB>name=^btn_
post<TAB>Bài đăng<TAB>name=^(label|title)_
máy chủ<TAB>server
```

## 6. Tính năng theo từng bản

- **v3.0.0 — AI TRÊN THIẾT BẠI (Google AI Edge / Gemma 3) + targetSdk 35 + Hilt DI**: nguồn dịch mới chất lượng LLM chạy nguyên trong máy — MediaPipe tasks-genai 0.10.35, mô hình **Gemma 3 1B** (tệp `.task` ~530MB tải từ Hugging Face litert-community một lần, SAF tự chép vào bộ nhớ app, mô hình cũ tự xoá trước khi chép mô hình mới); bật trong Cài đặt card **"AI TRÊN THIẾT BẠI"**; chỉ hiện khi Android 12+ và ≥ 4GB RAM — máy cũ nguồn tự ẩn và không bao giờ đụng native MediaPipe (minSdk giữ 24 nhờ overrideLibrary + guard API 31 trong code); **chuỗi 6 lớp** bộ nhớ → khớp mờ → ML Kit → **on-device AI** → Lingva → AI cloud — nguồn on-device đứng TRƯỚC nhóm online đúng nguyên tắc offline-first; **bể engine refcount** — 6 worker + chuỗi Trung dùng chung 1 mô hình đã nạp (~600MB RAM cho cả lượt dịch, chain đóng trong finally nhả về 0 tham chiếu, chuỗi Trung giữ 1 chuỗi dùng lại mọi câu); mỗi câu một `LlmInferenceSession` riêng chống dồn ngữ cảnh, timeout 120s; cùng chuẩn an toàn provider cloud: null mềm + echo mềm + suy giam 3 lỗi + clean đầu ra + prompt giữ placeholder/thẻ đi qua cổng QA; **targetSdk 35 (Android 15)** — hệ thống ÉP nội dung vẽ tràn sau thanh hệ thống: helper WindowInsets (thanh + bàn phím IME) áp tập trung tại `App.kt` cho MỌI Activity qua ActivityLifecycleCallbacks — không sửa từng màn hình, máy cũ không đổi gì, bàn phím mở danh sách tự co; **Hilt DI (Dagger 2.57.2)** — `@HiltAndroidApp`, `AppModule` singleton OkHttpClient / SettingsStore / TranslationMemory / UpdateChecker (1 pool kết nối HTTP2, Room mở đúng 1 lần), `SettingsActivity @AndroidEntryPoint`; fix xung đột javapoet — ép 1.13.0 trên buildscript classpath (AGP 8.6.1 khai báo 1.10.0 thiếu `ClassName.canonicalName()` — google/dagger #3068/#4976); +9 test `OnDeviceAiProviderTest` (tổng 188 test JVM).
- **v2.6.0 — GOM BATCH AI + XUẤT/NHẬP BỘ NHỚ DỊCH + MATERIAL YOU**: **dịch theo lô** — chuỗi "sạch" (không placeholder/thẻ/entity) gói thành mảng JSON gửi MỘT request AI thay vì từng chuỗi (giảm 10-50 lần số request: đỡ đốt rate limit/chi phí/RTT); `translateBatch` giữ đúng thứ tự, phản hồi lệch kích thước = cả lô null mềm (tuyệt đối không ghép lệch); retry tạm thời y hệt dịch lẻ; pre-pass trong worker nền (4 slice song song) ấm bộ nhớ dịch trước khi worker lẻ chạy — worker phục vụ NGAY từ bộ nhớ; **xuất/nhập TM** trong Cài đặt: TMX 1.4 chuẩn trao đổi CAT (OmegaT/Trados/memoQ dùng được) + CSV RFC 4180 (bảng tính) — nhập qua SAF không cần quyền, tự loại rỗng/"null", bản trùng đè bằng bản nhập, parse khoan dung file ngoài (entity XML đầy đủ, lang biến thể en-US↔en, tu thiếu phía bỏ qua không chết import); **Material You** — màu động theo wallpaper Android 12+ (Application class `App.kt` + DynamicColors; Android 11 trở xuống giữ bảng màu tĩnh); +15 test (8 batch MockWebServer + 7 ExchangeTest — tổng 179 test JVM).