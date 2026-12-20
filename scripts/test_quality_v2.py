#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
QA test cho pipeline ngôn ngữ v1.3.0 của ApkTranslator.
Mô phỏng logic của UiGlossary.lookup / UiGlossary.polish / Phrasebook.lookup /
VietnamesePolisher.deepPolish bằng Python để bắt lỗi logic TRƯỚC khi build
Kotlin (vì ML Kit không chạy được trong sandbox).

Chạy: python3 scripts/test_quality_v2.py  ->  thoát 0 nếu tất cả PASS.
"""
import re
import sys

# ================= Mô phỏng UiGlossary =================
TERMS = {
    "settings": "Cài đặt", "not now": "Để sau", "delete": "Xóa",
    "are you sure": "Bạn có chắc không", "loading": "Đang tải",
    "wi-fi": "Wi-Fi", "like": "Thích", "save": "Lưu", "no results found": "Không tìm thấy kết quả nào",
    "read": "Đã đọc", "order": "Đặt hàng", "nice": "Tuyệt", "wait": "Chờ",
    # v1.3.0 additions (kiểm tra tồn tại)
    "create account": "Tạo tài khoản", "privacy policy": "Chính sách quyền riêng tư",
    "mark all as read": "Đánh dấu tất cả đã đọc", "add to cart": "Thêm vào giỏ",
    "check your connection and try again": "Kiểm tra kết nối và thử lại",
    "just now": "Vừa xong", "monday": "Thứ Hai", "copy link": "Sao chép liên kết",
    "file format not supported": "Định dạng tệp không được hỗ trợ",
}
PROPER_NOUNS = {"ok", "wi-fi", "wifi", "duet", "tiktok", "youtube", "iphone",
                "ios", "x", "pro", "premium", "hot", "zalo", "momo"}
TRAILING_PUNCT = re.compile(r"(…|\.{3}|[!?:;,.])$")
SPACE_BEFORE_PUNCT = re.compile(r"\s+([,.!?;:…])")
MULTI_SPACE = re.compile(r"[\u00A0\u2007\u202F \t]{2,}")
PAIR_FIXES = [
    ("settings", re.compile(r"(?i)\bthiết (?:lập|đặt)\b"), "cài đặt"),
    ("storage", re.compile(r"(?i)\bkho lưu trữ\b"), "bộ nhớ"),
    ("profile", re.compile(r"(?i)\bhồ sơ(?: cá nhân)?\b"), "trang cá nhân"),
    ("download", re.compile(r"(?i)\btải về\b"), "tải xuống"),
    ("password", re.compile(r"(?i)\bmật mã\b"), "mật khẩu"),
    ("email", re.compile(r"(?i)\bthư điện tử\b"), "email"),
    ("update", re.compile(r"(?i)\bnâng cấp\b"), "cập nhật"),
    ("internet", re.compile(r"(?i)\bmạng internet\b"), "Internet"),
    ("delete", re.compile(r"(?i)\bloại bỏ\b"), "xóa"),
]
QUOTE_CHARS = "\"'“”‘’«»"
MAX_LEN = 64


def is_proper_noun(w):
    return w.lower() in PROPER_NOUNS


def apply_case(source, out):
    letters = sum(1 for c in source if c.isalpha())
    if letters >= 2 and source == source.upper():
        return out.upper()
    src_first = next((c for c in source if c.isalpha()), None)
    if src_first and src_first.islower():
        # python re không hỗ trợ \p{L} — dùng isalpha scan
        idx = next((i for i, c in enumerate(out) if c.isalpha()), None)
        if idx is None:
            return out
        end = idx
        while end < len(out) and out[end].isalpha():
            end += 1
        w = out[idx:end]
        if not all(c.isupper() for c in w if c.isalpha()) and w.lower() not in PROPER_NOUNS:
            head_end = next((i for i, c in enumerate(out) if c.isspace()), len(out))
            if out[:head_end].lower() not in PROPER_NOUNS:
                return out[:idx] + w.lower()[0] + w[1:] + out[end:]
    return out


def lookup(core):
    if len(core) > MAX_LEN:
        return None
    start, end = 0, len(core)
    while end - start >= 2 and core[start] in QUOTE_CHARS and core[start] == core[end - 1]:
        start += 1
        end -= 1
    inner = core[start:end].strip()
    if not inner:
        return None
    m = TRAILING_PUNCT.search(inner)
    punct = m.group(0) if m else ""
    stem = inner[:m.start()].strip() if m else inner
    value = TERMS.get(stem.lower().replace("’", "'"))
    if value is None:
        return None
    return apply_case(inner, value + punct)


def mirror_trailing_punct(source, out):
    s = TRAILING_PUNCT.search(source)
    o = TRAILING_PUNCT.search(out)
    sv = s.group(0) if s else None
    ov = o.group(0) if o else None
    if sv == ov:
        return out
    body = out[:out.rindex(ov)].rstrip() if ov else out
    return body + (sv or "")


def preserve_case(matched, fixed):
    first = next((c for c in matched if c.isalpha()), None)
    if first and first.isupper():
        return fixed[0].upper() + fixed[1:]
    return fixed


def polish(source, translated):
    out = translated.strip()
    if not out or out == "null":
        return translated
    lower = source.lower()
    for kw, wrong, fixed in PAIR_FIXES:
        if kw in lower:
            out = wrong.sub(lambda mm, f=fixed: preserve_case(mm.group(0), f), out)
    out = out.replace("XOÁ", "XÓA").replace("Xoá", "Xóa").replace("xoá", "xóa")
    out = re.sub(r"(?i)\bwifi\b", "Wi-Fi", out)
    out = SPACE_BEFORE_PUNCT.sub(r"\1", out)
    out = MULTI_SPACE.sub(" ", out)
    out = out.strip()
    out = mirror_trailing_punct(source, out)
    return apply_case(source, out)


# ================= Mô phỏng Phrasebook =================
PHRASES = {
    "please check your internet connection and try again": "Vui lòng kiểm tra kết nối Internet và thử lại",
    "are you sure you want to delete this photo": "Bạn có chắc chắn muốn xóa ảnh này không",
    "upload failed please try again": "Tải lên thất bại, vui lòng thử lại",
    "no comments yet": "Chưa có bình luận nào",
}
PHRASE_MAX = 160


def phrasebook_lookup(core):
    if len(core) > PHRASE_MAX:
        return None
    start, end = 0, len(core)
    while end - start >= 2 and core[start] in QUOTE_CHARS and core[start] == core[end - 1]:
        start += 1
        end -= 1
    inner = core[start:end].strip()
    if not inner:
        return None
    m = TRAILING_PUNCT.search(inner)
    punct = m.group(0) if m else ""
    stem = inner[:m.start()].strip() if m else inner
    value = PHRASES.get(stem.lower().replace("’", "'"))
    if value is None:
        return None
    return apply_case(inner, value + punct)


# ================= Mô phỏng VietnamesePolisher =================
SOURCE_TERM_FIXES = [
    ("password", re.compile(r"(?i)\bmật mã\b"), "mật khẩu"),
    ("profile", re.compile(r"(?i)\bhồ sơ(?: cá nhân)?\b"), "trang cá nhân"),
    ("download", re.compile(r"(?i)\btải về\b"), "tải xuống"),
]
DUPLICATED_WORD = re.compile(
    r"\b(của|đã|để|là|và|các|những|này|đó|không|được|bị|sẽ|cần|muốn|thì|vậy|nữa|ra|theo|cho|từ|khi)\b\s+\1\b",
    re.IGNORECASE)
CAC_BAN = re.compile(r"\bcác bạn\b", re.IGNORECASE)
PROPER_NOUN_GUARD = {"iphone", "ipad", "ios", "facebook", "youtube", "tiktok",
                     "instagram", "zalo", "gmail", "google", "x"}


def capitalize_first(source, out):
    src_first = next((c for c in source if c.isalpha()), None)
    if not src_first or not src_first.isupper():
        return out
    if source == source.upper():
        return out
    idx = next((i for i, c in enumerate(out) if c.isalpha()), None)
    if idx is None:
        return out
    end = idx
    while end < len(out) and out[end].isalpha():
        end += 1
    w = out[idx:end]
    if w[0].isupper():
        return out
    if w.lower() in PROPER_NOUN_GUARD or is_proper_noun(w.lower()):
        return out
    head_end = next((i for i, c in enumerate(out) if c.isspace()), len(out))
    head = out[:head_end].lower()
    if head in PROPER_NOUN_GUARD or is_proper_noun(head):
        return out
    return out[:idx] + w[0].upper() + w[1:] + out[end:]


def deep_polish(source, translated):
    out = translated
    if not out.strip():
        return translated
    lower = source.lower()
    for kw, wrong, fixed in SOURCE_TERM_FIXES:
        if kw in lower:
            out = wrong.sub(lambda mm, f=fixed: preserve_case(mm.group(0), f), out)
    # Bỏ từ lặp (chạy 2 lần để bắt "của của của")
    out = DUPLICATED_WORD.sub(r"\1", out)
    out = DUPLICATED_WORD.sub(r"\1", out)
    out = CAC_BAN.sub("bạn", out)
    out = capitalize_first(source, out)
    return out


# ================= Kịch bản kiểm tra =================
PASS = 0
FAIL = 0


def check(name, got, expect):
    global PASS, FAIL
    ok = got == expect
    if ok:
        PASS += 1
        print(f"  PASS  {name}: {got!r}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}: got {got!r}, expect {expect!r}")


def main():
    print("== UiGlossary.lookup ==")
    check("settings", lookup("Settings"), "Cài đặt")
    check("SETTINGS", lookup("SETTINGS"), "CÀI ĐẶT")
    check("not now", lookup("Not now"), "Để sau")
    check("are you sure?", lookup("Are you sure?"), "Bạn có chắc không?")
    check("loading...", lookup("Loading..."), "Đang tải...")
    check("delete", lookup("delete"), "xóa")
    check("no results found", lookup("No results found"), "Không tìm thấy kết quả nào")
    check("unknown", lookup("Some random long text not in dict"), None)
    check("too long", lookup("a" * 80), None)
    check("quoted", lookup("\"Settings\""), "Cài đặt")
    check("v1.3.0 add", lookup("Create account"), "Tạo tài khoản")
    check("v1.3.0 privacy", lookup("Privacy Policy"), "Chính sách quyền riêng tư")
    check("v1.3.0 cart", lookup("Add to cart"), "Thêm vào giỏ")
    check("v1.3.0 monday", lookup("Monday"), "Thứ Hai")
    check("v1.3.0 copy link", lookup("Copy link"), "Sao chép liên kết")

    print("== UiGlossary.polish ==")
    check("term settings", polish("Settings", "Thiết lập chung"), "Cài đặt chung")
    check("term storage", polish("Storage", "Kho lưu trữ trong"), "Bộ nhớ trong")
    check("term profile", polish("Profile", "Hồ sơ cá nhân của bạn"), "Trang cá nhân của bạn")
    check("term password", polish("Password", "Nhập mật mã"), "Nhập mật khẩu")
    check("term email", polish("Email", "Gửi tới thư điện tử"), "Gửi tới email")
    check("term update", polish("Update", "Nâng cấp ứng dụng"), "Cập nhật ứng dụng")
    check("term delete", polish("Delete", "Loại bỏ ảnh?"), "Xóa ảnh")
    check("wifi fix", polish("wifi", "kết nối wifi"), "kết nối Wi-Fi")
    check("xoá fix", polish("Delete", "xoá"), "xóa")
    check("space punct", polish("Hello", "Xin chào  !"), "Xin chào")
    check("mirror punct ?", polish("Are you ok?", "Bạn có ổn"), "Bạn có ổn?")
    check("mirror punct .", polish("Done.", "Xong"), "Xong.")
    check("mirror punct …", polish("Loading…", "Đang tải"), "Đang tải…")
    check("lowercase src", polish("save now", "Lưu ngay"), "lưu ngay")
    check("proper noun head", polish("wi-fi settings", "Wi-Fi không có"), "Wi-Fi không có")
    check("all caps src", polish("SAVE", "Lưu"), "LƯU")

    print("== Phrasebook.lookup ==")
    check("full sentence", phrasebook_lookup(
        "Please check your internet connection and try again"),
        "Vui lòng kiểm tra kết nối Internet và thử lại")
    check("full sentence ?", phrasebook_lookup(
        "Are you sure you want to delete this photo?"),
        "Bạn có chắc chắn muốn xóa ảnh này không?")
    check("phrase unknown", phrasebook_lookup("Totally unknown sentence here"), None)
    check("phrase too long", phrasebook_lookup("a" * 170), None)

    print("== VietnamesePolisher.deepPolish ==")
    check("dup words", deep_polish("Your profile",
                                   "Trang của của bạn"), "Trang của bạn")
    check("dup words 3x", deep_polish("Settings",
                                      "Cài đã đã xong"), "Cài đã xong")
    check("cac ban", deep_polish("Follow us",
                                 "Theo dõi chúng tôi để cập nhật các bạn nhé"),
          "Theo dõi chúng tôi để cập nhật bạn nhé")
    check("cap first", deep_polish("Delete this",
                                   "xóa mục này?"), "Xóa mục này?")
    check("cap first proper", deep_polish("iPhone",
                                          "ứng dụng iPhone"),
          "ứng dụng iPhone")
    check("term fix pass", deep_polish("Password", "đặt mật mã mới"),
          "Đặt mật khẩu mới")

    print("== Pipeline tổng (Phrasebook -> Glossary -> ML Kit fake -> Polisher -> Polish) ==")

    def fake_mlkit(en):
        fake = {
            "Try reconnecting to the internet": "Thử kết nối lại với mạng internet của bạn",
            "Please wait while we verify your account": "Vui lòng chờ trong khi chúng tôi xác minh tài khoản của bạn",
        }
        return fake.get(en)

    def pipeline(en):
        ph = phrasebook_lookup(en)
        if ph:
            return ph
        gl = lookup(en)
        if gl:
            return gl
        tr = fake_mlkit(en)
        if not tr or tr == "null":
            return None
        return polish(en, deep_polish(en, tr))

    check("pipe phrasebook", pipeline("Please check your internet connection and try again"),
          "Vui lòng kiểm tra kết nối Internet và thử lại")
    check("pipe glossary", pipeline("Settings"), "Cài đặt")
    check("pipe mlkit+polish", pipeline("Try reconnecting to the internet"),
          "Thử kết nối lại với Internet của bạn")
    check("pipe mlkit echo", pipeline("Unknown totally text"), None)

    print(f"\nKết quả: {PASS} PASS / {FAIL} FAIL")
    sys.exit(1 if FAIL else 0)


if __name__ == "__main__":
    main()
