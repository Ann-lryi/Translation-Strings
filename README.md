# Dịch Tài Nguyên APK (ApkTranslator)

Ứng dụng Android **dịch các tệp tài nguyên (`strings.xml`, `arrays`, `plurals`...) của APK sang tiếng Việt** bằng AI chạy **ngay trên máy** (ML Kit On-Device Translation của Google).

- **Miễn phí 100%** — không cần API key, không tốn tiền.
- **Dịch offline** — chỉ cần mạng **một lần duy nhất** để tải mô hình (~30MB/ngôn ngữ), sau đó dịch không cần mạng, nhanh và ổn định.
- **An toàn aapt** — ứng dụng chỉ thay phần văn bản cần dịch, mọi ký tự kỹ thuật được giữ nguyên tuyệt đối, đảm bảo **đóng gói APK không lỗi**.
- **Cổng QA tự động (mới v1.6.0)** — hơn 25 bất biến kỹ thuật được kiểm tra trên từng bản dịch trước khi xuất; bản dịch vi phạm bất biến bị giữ nguyên bản gốc thay vì phá tệp.
- **An toàn đóng gói (mới v1.8.0)** — tự nhận diện quy ước escape của từng tệp (aapt/apktool hay xuất thô NP Manager) để bản dịch đúng quy ước, cộng **cổng OutputGuard** chặn mọi chuỗi phá tệp ngay lúc xuất: chuỗi lỗi tự về bản gốc, tệp không bao giờ hỏng khi đóng gói lại.
- **Dịch nguyên cả câu bằng mặt nạ (mới v1.6.0)** — placeholder/thẻ/entity bị đậy bằng mặt nạ có số thứ tự, máy dịch nhìn thấy nguyên câu hoàn chỉnh nên dịch đúng ngữ cảnh ("Page %d of %d" không còn bị cắt thành từng mảnh).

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
 5. AaptSanitizer + Spacing — escape ĐÚNG QUY ƯỚC TỆP (aapt: \', \"; plain:
                            giữ raw), thêm khoảng trắng quanh token với nguồn
                            không dấu cách (Trung/Nhật/Thái...)
 6. QaChecks + OutputGuard — hơn 25 bất biến; vi phạm ERROR → không xuất,
                            giữ bản gốc để tệp vẫn build được; WARN → ghi
                            vào qa-report.tsv để người dùng soát; lúc xuất
                            OutputGuard chặn nốt chuỗi phá tệp
```

Máy dịch được tách khỏi engine qua giao diện `TextTranslator` — toàn bộ logic trên **chạy được unit test trên JVM** (61 test) với bộ dịch giả lập; backend nào (ML Kit, LLM, mô hình cục bộ) cũng đi qua cùng lớp mặt nạ và cùng cổng QA.

## 3. Build APK — 2 cách

### Cách A: Dùng GitHub Actions (KHÔNG cần máy tính, không cần Android Studio)

Repo này đã kèm sẵn workflow `.github/workflows/build-apk.yml`:

1. Mỗi lần push code lên branch `main` (hoặc vào tab **Actions** → **Build APK** → **Run workflow**) là build tự chạy.
2. Đợi 3–6 phút, lần chạy chuyển sang dấu ✓ màu xanh là xong.
3. APK nằm ở 2 nơi:
   - Tab **Releases** → bản phát hành mới nhất → tải tệp `app-debug.apk` (cách dễ nhất, không cần đăng nhập);
   - Tab **Actions** → lần chạy vừa xong → mục **Artifacts** → `ApkTranslator-debug-apk`.
4. Copy APK vào điện thoại, cài đặt như bình thường.

Trình tự trong CI (v1.8.0): **QA dữ liệu Python → 61 unit test JVM → mới đóng gói APK**. Test hỏng thì không build APK, không phát hành APK lỗi.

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

- **v1.8.0 — sửa lỗi "đóng gói lại báo SAVE_TARGET_MISSING" (chẩn đoán từ tệp thật 9.306 chuỗi `string_origin.xml`/`string_dich.xml`)**: **D18** — tệp xuất thô từ arsc (NP Manager) bị app thêm 335 escape `\'`/`\"` lệch quy ước → giờ tự nhận diện quy ước tệp (PLAIN giữ dấu nháy raw, AAPT escape đúng chuẩn), không nhân đôi `%`; **D19** — chuỗi entity kép `&amp;amp;` bị tách và chèn khoảng trắng thành `&amp; amp;` → giữ nguyên khối; **D20** — 61/70 xuống dòng RAW bị máy dịch nuốt → xuống dòng là token giữ nguyên + ranh giới dòng trong chế độ mặt nạ; **D21** — placeholder `{searchTerms}`/`{google:baseURL}` bị dịch thành `{sefttersms}`/`{Google: basurl}` → token giữ nguyên; **D22** — 92 chuỗi tiếng Trung còn sót khi nguồn chọn "en" → router Trung→Việt bằng bộ dịch zh riêng (Phồn→Giản → từ điển → dịch, còn Hán thì rơi về 1.303 mục offline); **D23** — 12 chuỗi dài 395–2.249 ký tự bị giữ tiếng Anh do timeout → chia theo câu, timeout thích ứng; emoji mất (📅📊📰🧠) bị chặn bằng `EMOJI_MISMATCH`; **cổng OutputGuard** lúc xuất: chuỗi hỏng tự về bản gốc, tệp lệch cấu trúc tự hoàn nguyên — tệp xuất không thể phá khâu đóng gói; 9 test `RepackSafetyTest` khóa toàn bộ; khóa tiến độ lên pipeline v4 (bản dịch pipeline cũ không tái sử dụng).
- **v1.7.1 — hoàn thiện tài liệu & công cụ**: README cập nhật đúng kiến trúc v1.7.0 (mặt nạ nguyên câu, cổng QA, từ điển người dùng, số liệu chính xác); hướng dẫn đầy đủ `user_glossary.tsv`; 2 script Python tự định vị gốc repo (không còn path cứng); CI chạy QA Python trước khi test/đóng gói; lưu lựa chọn ngôn ngữ nguồn theo **mã** thay vì vị trí trong danh sách.
- **v1.7.0 — nối engine mới vào ứng dụng**: mặt nạ nguyên câu dùng chung giữa 4 worker (cầu đao tự tắt khi tỉ lệ thất bại quá 30% sau 40 mẫu); nạp `user_glossary.tsv` từ thư mục người dùng chọn; xuất `qa-report.tsv` (cột: trạng thái, tệp, tên, mã lỗi, nguồn, bản dịch — mở bằng Excel/Sheets); chuỗi vi phạm bất biến QA không được xuất (giữ bản gốc, tệp luôn build được); ScanCache được tái dùng khi quay về màn hình chính (không parse lại XML); xuất ghi đè tệp cùng tên; hủy coroutine nền khi đóng màn hình; CI chạy 52 test JVM trước khi đóng gói; khóa tiến độ có phiên bản pipeline v3.
- **v1.6.0 — cải tiến AI lớn (sửa 15/17 lỗi D1–D17 + dịch nguyên câu bằng mặt nạ + cổng QA + 52 test)**: camelCase giữ hoa (iPhone); PAIR_FIX theo ranh giới từ; từ điển UI phân theo ngôn ngữ nguồn; chuỗi IN HOA Latin mới được giữ nguyên (chữ Hán/Thái/Hindi luôn được dịch — sửa lỗi "toàn tiếng Trung" còn sót); `%` chỉ nhân đôi khi thật sự là chuỗi định dạng; CDATA không bị escape `&`/`<`; email không bị cắt đôi; tag tự đóng không nuốt chuỗi kế tiếp; comment XML được che; chuỗi bọc nháy giữ nguyên nháy bọc; `&` thoát được escape; positionify tính trên toàn chuỗi; phát hiện tiếng Việt chỉ dựa chữ riêng Việt (không nhầm Pháp/Bồ Đào Nha); khóa tiến độ có PIPELINE_VERSION; cổng QA 26 kiểm tra bất biến nằm trong engine.
- **v1.5.0 — chống chết dịch khi máy thiếu Google Play Services**: tải mô hình thất bại **không còn chặn quy trình** — tự rơi về bộ từ điển Trung→Việt **1303 mục chạy 100% offline** (phân đoạn khớp dài nhất + đảo ngữ sở hữu "我的订单" → "Đơn hàng của tôi"); 8 lần ML Kit thất bại liên tiếp thì tạm bỏ qua ML Kit cho phiên; kết quả từ điển được đếm và hiển thị thống kê.
- **v1.4.0 — sửa lỗi "dịch xong vẫn còn tiếng Trung"**: bộ lọc "giữ nguyên chữ IN HOA ngắn" chỉ áp dụng cho chữ Latin (trước đây nhầm cả chữ Hán nên mọi chuỗi Trung ngắn bị giữ nguyên); chuẩn hóa **Phồn thể → Giản thể** bằng bảng 3.751 ký tự sinh từ OpenCC trước khi dịch; ML Kit "nghe lại" bản gốc Trung bị coi là THẤT BẠI (không lọt chuỗi Trung vào kết quả, không bị cache); kết quả còn sót chữ Hán > 30% tự thử lại; **chuỗi lỗi KHÔNG lưu tiến độ** — lần chạy sau tự dịch lại đúng các chuỗi đó + 1 lượt sweep thử lại cuối lượt; dấu câu Trung (。！？...) tự đổi sang dấu Latin chuẩn Việt.
- **v1.3.1 — tăng tốc, không đơ, không quét 2 lần**: kết quả quét/parse ở màn hình chính được tái dùng ở màn hình dịch qua `ScanCache`; parse chạy song song 4 tệp trên luồng IO; 4 worker dịch song song; checkpoint ghi theo lô (flush mỗi 25 dòng); hộp thoại báo lỗi rõ ràng khi pipeline gặp sự cố, tiến độ vẫn giữ nguyên.
- **v1.3.0 — giao diện Material 3 mới + bản dịch trực tiếp + chống treo**: card hiện đại, dark mode tự động; feed "gốc → bản dịch" cập nhật 200ms; mỗi câu hỏi có thời hạn 12 giây, watchdog tự tạm dừng nếu 90 giây không có tiến độ; cache chuỗi dùng chung; quét tệp song song; RecyclerView + DiffUtil cuộn mượt.
- **v1.2.0–v1.2.x — từ điển UI chuẩn + dịch đúng cụm có dấu nháy**: nhãn UI phổ biến trả bằng cách diễn đạt chuẩn trong app Android tiếng Việt; `don\'t` không còn bị tách đôi; emoji giữ nguyên 100%.
- **Nền tảng**: dịch tiếp (resume) qua `progress.jsonl` theo hash từng chuỗi gốc; tạm dừng/tiếp tục/dừng an toàn mọi lúc; xuất `values-vi/` qua SAF (ROM chặn ghi thì fallback vào bộ nhớ riêng của app); công tắc "Dịch lại toàn bộ"; nút "Xóa tiến độ" có xác nhận; 14 ngôn ngữ nguồn: Anh, Trung, Nhật, Hàn, Thái, Pháp, Đức, Tây Ban Nha, Nga, Indonesia, Bồ Đào Nha, Ý, Thổ Nhĩ Kỳ, Hindi.

## 7. Giới hạn & mẹo kiểm tra

- ML Kit là mô hình dịch "truyền thống" trên thiết bị: nhanh, miễn phí, nhưng **chất lượng thấp hơn AI LLM** — câu dài, câu slang, thuật ngữ game có thể chưa mượt. Nên mở lại `values-vi/strings.xml` soát vài chuỗi quan trọng (menu chính, nút bấm), hoặc dùng `qa-report.tsv` để soát theo cảnh báo.
- Chuỗi chỉ là từ viết hoa ngắn (OK, APP, VIP...), có số (v1.2), URL, `@string/` sẽ được **giữ nguyên** — đó là chủ đích. Với tiếng Trung, bộ lọc này không áp dụng: **mọi chuỗi Trung đều được đưa qua dịch**.
- Tiếng Trung: bản Phồn thể tự chuyển thành Giản thể trước khi dịch; 280 nhãn UI thông dụng lấy từ từ điển Trung→Việt chuẩn, 142 câu nguyên khối (Anh + Trung) trả câu Việt chuẩn ngay lập tức; phần còn lại do ML Kit dịch; máy không có GMS thì từ điển offline 1303 mục đảm nhiệm.
- Chuỗi nào vẫn lỗi sau khi đã thử lại (rất hiếm) sẽ **không bị "kỵ" vào tiến độ**: quay lại màn hình chính bấm "Bắt đầu dịch" là app tự thử lại đúng những chuỗi đó.
- Bản dịch vi phạm bất biến QA (placeholder sai, thẻ thiếu...) bị giữ nguyên bản gốc để tệp luôn build được — xem lý do trong `qa-report.tsv` (trạng thái `TU_CHOI` / `CAN_SOAT`).
- File > 46.000 chuỗi dịch mất khoảng 15–45 phút tùy máy; có thể để máy chạy ngầm nhờ tính năng dịch tiếp.

## 8. Kiểm thử & QA

- **61 unit test JVM** (không cần thiết bị/emulator) khóa toàn bộ logic: bất biến aapt (Phase1RegressionTest cho D1–D17), pipeline mặt nạ (MaskedPipelineTest, MaskLabTest), kho corpus bất biến (InvariantCorpusTest), cổng QA (QaChecksTest, QaGateTest), vòng đọc→dịch→ghép = tệp gốc (EndToEndTest), script (ScriptsTest), **an toàn đóng gói (RepackSafetyTest cho D18–D23 + OutputGuard)**. CI chạy test trước khi đóng gói — test hỏng thì không phát hành APK.
- **QA Python** (chạy trong CI và chạy tay được ngay trên repo):
  - `scripts/test_quality_v2.py` — mô phỏng pipeline ngôn ngữ (từ điển, sổ câu, làm mềm, tổng hợp) — 45 khẳng định;
  - `scripts/qa_v140_cjk.py` — mô phỏng logic chống "dính" tiếng Trung trên 126 chuỗi Trung thực tế — 13 nhóm kiểm tra (A–E).
- Chạy tay:

```bash
pip install opencc-python-reimplemented
python3 scripts/test_quality_v2.py
python3 scripts/qa_v140_cjk.py
```

## 9. Cấu trúc mã nguồn

```
app/src/main/java/com/zai/apktranslator/
├── MainActivity.kt              # Chọn thư mục, quét tệp song song (4 luồng), chọn ngôn ngữ nguồn, lưu ScanCache
├── TranslationActivity.kt       # Dịch (4 worker song song + tick 200ms + watchdog 90s), pause/resume,
│                                #   router Trung (zh probe + worker zh), nạp user_glossary.tsv,
│                                #   xuất qa-report.tsv, xuất values-vi + báo cổng OutputGuard
├── core/
│   ├── ResourceModels.kt        # Mô hình dữ liệu (ResFile, TranslatableUnit, EscapeMode) + PIPELINE_VERSION
│   ├── ScanCache.kt             # Cache kết quả quét/parse giữa 2 màn hình — không quét 2 lần
│   ├── ResParser.kt             # Parser raw-text: tìm <string>/<item>/<plurals> + vị trí body, che comment,
│   │                            #   tự nhận diện quy ước escape của tệp (PLAIN/AAPT)
│   ├── AaptRules.kt             # PlaceholderProtector (tách token: entity kép, newline RAW, {tu_khoa}...)
│   │                            #   + AaptSanitizer (escape đúng quy ước, positionify) + QuoteWrapper
│   ├── Scripts.kt               # Phân loại chữ viết theo dải Unicode (Hán, Kana, Thái...)
│   ├── ResScanner.kt            # Quét XML qua SAF
│   ├── ResSplicer.kt            # Ghép bản dịch vào raw text qua cổng OutputGuard (thuần Kotlin)
│   ├── OutputGuard.kt           # (mới v1.8.0) Cổng an toàn đóng gói: chuỗi hỏng → bản gốc, tệp lệch cấu trúc → hoàn nguyên
│   └── Exporter.kt              # Tạo values-vi/, ghi tệp (ghi đè cùng tên), fallback bộ nhớ app
├── translate/
│   ├── TextTranslator.kt        # Giao diện bộ dịch — engine test JVM được, thay backend không sửa engine
│   ├── MlKitTranslator.kt       # AI dịch offline ML Kit (timeout thích ứng + chia câu >1500 ký tự + echo-guard + suy giảm thích ứng GMS)
│   ├── TranslationEngine.kt     # Pipeline 1 chuỗi: mặt nạ nguyên câu → từ điển → router Trung → dịch → làm mềm → escape đúng quy ước → cổng QA
│   ├── MaskCodec.kt             # MaskStyle/MaskHealth/MaskedLines — dịch nguyên câu bằng mặt nạ {0}/[#1] + MaskLab đo thực nghiệm
│   ├── Cjk.kt                   # Nhận diện chữ CJK + bảng Phồn→Giản 3.751 ký tự (sinh từ OpenCC)
│   ├── UiGlossary.kt            # Từ điển UI chuẩn 808 nhãn (Anh) + 280 nhãn Trung→Việt + bộ tự nhiên hóa
│   ├── Phrasebook.kt            # Sổ câu nguyên khối 142 câu (tiếng Anh + tiếng Trung)
│   ├── ZhDictionary.kt          # Động cơ từ điển offline 1303 mục Trung→Việt (blob nén DEFLATE+Base64)
│   ├── ZhDictData1.kt / ZhDictData2.kt  # Dữ liệu từ điển offline (2 phần)
│   ├── ZhDictionaryExt.kt       # Phân đoạn khớp dài nhất + đảo ngữ sở hữu cho câu dài
│   ├── UserGlossary.kt          # Từ điển thuật ngữ người dùng (TSV, cờ cs/dnt/name=)
│   ├── VietnamesePolisher.kt    # Lớp tự nhiên hóa chuyên sâu tiếng Việt (thuật ngữ theo từ khóa gốc, từ lặp, viết hoa)
│   └── Spacing.kt               # Thêm khoảng trắng quanh token cho nguồn không dấu cách (Trung/Nhật/Thái...)
├── qa/
│   ├── QaChecks.kt              # Cổng QA: kiểm tra bất biến (ERROR chặn xuất, WARN ghi báo cáo; + EMOJI_MISMATCH, NEWLINE_MISMATCH)
│   ├── QaReport.kt              # Thu kết quả đa luồng + xuất qa-report.tsv
│   └── QaSink.kt                # Giao diện nhận kết quả QA
├── store/
│   └── CheckpointStore.kt       # Lưu tiến độ (jsonl, ghi lô 25 dòng) — tính năng dịch tiếp
└── ui/
    ├── FileAdapter.kt           # RecyclerView danh sách tệp (DiffUtil)
    └── LogAdapter.kt            # RecyclerView bản dịch trực tiếp (DiffUtil)

app/src/test/java/com/zai/apktranslator/
├── RepackSafetyTest.kt          # (mới v1.8.0) 9 test an toàn đóng gói (D18–D23 + OutputGuard)
├── Phase1RegressionTest.kt ...  # 61 test JVM tổng cộng (khóa toàn bộ pipeline)

scripts/
├── gen_t2s.py                   # Sinh bảng Phồn→Giản từ OpenCC → Cjk.kt (không viết tay)
├── test_quality_v2.py           # QA mô phỏng pipeline ngôn ngữ (45 khẳng định)
├── qa_v140_cjk.py               # QA v1.4.0: logic chống "dính" tiếng Trung trên 126 chuỗi thực tế
└── upgrade/apply_v160.py        # Script áp các vá v1.6.0 còn hoãn (đã áp xong, giữ lại để tham khảo)

.github/workflows/build-apk.yml  # CI: QA Python → 61 test JVM → assembleDebug → Release
```

## 10. Giấy phép & ghi chú

- Dùng ML Kit Translation của Google theo điều khoản của Google Play Services.
- Mã nguồn dự án: có thể tự do chỉnh sửa, tái sử dụng cho mục đích cá nhân.
- Chỉ dịch tài nguyên APK mà bạn có quyền sử dụng.
