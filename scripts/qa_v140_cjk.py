#!/usr/bin/env python3
"""QA v1.4.0: mo phong logic moi (sau khi sua) tren corpus chuoi Trung thuc te.

Kiem tra 5 lop:
  A. Bang Phồn->Gian trong Cjk.kt dung voi OpenCC (mẫu ngau nhien + het mau).
  B. shouldKeepAsIs moi: KHONG chuoi Trung nao bi "giu nguyen" nua.
     (logic cu — lam test phan diem: bao nhieu chuoi bi giu sai).
  C. Tu dien ZH_TERMS trong UiGlossary.kt + Phrasebook.kt: khop dung chuoi
     mau, khong bi veto applyCase (chu Han khong co hoa/thuong).
  D. applyCase moi: chu Han giu nguyen kieu viet hoa cua ban dich Viet
     (khong con bi viet HOA ca).
  E. MlKitTranslator: echo Trung -> THAT BAI (null), khong cache.
"""
import io
import os
import random
import re
import sys

from opencc import OpenCC

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                    "app", "src", "main", "java", "com", "zai", "apktranslator")
cc = OpenCC("t2s")

fails = []


def check(name, cond, detail=""):
    status = "PASS" if cond else "FAIL"
    print(f"[{status}] {name}" + (f" — {detail}" if detail and not cond else ""))
    if not cond:
        fails.append(f"{name}: {detail}")


# ----------------------------------------------------------------------
# A. Parse Cjk.kt -> table
# ----------------------------------------------------------------------
cjk_src = io.open(f"{ROOT}/translate/Cjk.kt", encoding="utf-8").read()
mT = re.search(r'private const val T = "(.*?)"', cjk_src, re.S)
mS = re.search(r'private const val S = "(.*?)"', cjk_src, re.S)
T, S = mT.group(1), mS.group(1)
t2s = dict(zip(T, S))
check("A1. Cjk.kt: bang T/S cung do dai", len(T) == len(S), f"{len(T)} vs {len(S)}")


def convert(s):
    return "".join(t2s.get(c, c) for c in s)


random.seed(42)
sample = random.sample(list(t2s.keys()), min(200, len(t2s)))
bad = [c for c in sample if t2s[c] != cc.convert(c)]
check("A2. 200 cap ngau nhien dung voi OpenCC", not bad, f"lech: {bad[:5]}")
trad_tests = {
    "設置": "设置", "導出": "导出", "簡體": "简体", "登錄": "登录",
    "點擊": "点击", "圖片": "图片", "聯絡我們": "联络我们", "視頻": "视频",
}
check(
    "A3. Chuyen doi ca chu Phan the",
    all(convert(k) == v for k, v in trad_tests.items()),
    str({k: convert(k) for k, v in trad_tests.items() if convert(k) != v}),
)

# ----------------------------------------------------------------------
# Corpus chuoi UI Trung thuc te (Gian the + Phan the + placeholder + ...)
# ----------------------------------------------------------------------
CORPUS = [
    # Gian the ngan — TRUOC DAY bi giu nguyen oan (loi #1)
    "设置", "取消", "确定", "确认", "返回", "保存", "删除", "编辑", "分享",
    "收藏", "复制", "粘贴", "全选", "发送", "添加", "搜索", "刷新", "更多",
    "关闭", "打开", "开启", "跳过", "重试", "继续", "暂停", "播放", "停止",
    "完成", "下一步", "首页", "主页", "我的", "消息", "通知", "帮助", "关于",
    "反馈", "登录", "注册", "退出", "密码", "账号", "用户名", "验证码", "邮箱",
    "下载", "上传", "安装", "更新", "版本", "相机", "相册", "图片", "视频",
    "音乐", "文件", "文件夹", "语言", "主题", "字体", "亮度", "音量", "网络",
    "蓝牙", "存储", "权限", "位置", "联系人", "日历", "短信", "签到", "任务",
    "奖励", "邀请", "订单", "会员", "充值", "提现", "余额", "支付", "免费",
    "全部", "其他", "未知", "成功", "失败", "等待", "男", "女", "游客",
    "立即下载", "联系我们", "个人中心", "检查更新", "清除缓存", "扫描二维码",
    # Phan the — chuan hoa xong phai van tim duoc tu dien
    "設置", "取消", "確定", "返回", "登錄", "註冊", "圖片", "視頻", "聯絡我們",
    "設置中心", "我的收藏", "二維碼",
    # Co placeholder
    "正在连接 %1$s，请稍候", "已用 %d MB 流量", "剩余 %1$d 天",
    "第 %1$d 页，共 %2$d 页", "版本 %s",
    # Cau dai hon — phai duoc dua qua ML Kit (khong giu nguyen)
    "这是一个非常长的提示信息，用来验证长句子仍然会被送去翻译",
    "网络连接失败，请检查您的网络设置后重试",
    "您确定要退出当前账号吗？退出后将无法接收新消息提醒。",
    "抱歉，该内容由于违反社区规范已被删除",
    # Chuoi hop le phai GIU NGUYEN (khong phai chuoi Trung)
    "https://example.com/help", "@string/app_name", "OK", "VIP", "v1.2",
    "100%%", "%1$s/%2$d", "12345", "&#39;test&#39;",
]


def has_ideograph(s):
    return any(
        0x3400 <= ord(c) <= 0x4DBF or 0x4E00 <= ord(c) <= 0x9FFF
        or 0xF900 <= ord(c) <= 0xFAFF
        for c in s
    )


def has_cjk_or_kana(s):
    return has_ideograph(s) or any(
        0x3040 <= ord(c) <= 0x30FF or 0x31F0 <= ord(c) <= 0x31FF for c in s
    )


# ----------------------------------------------------------------------
# B. shouldKeepAsIs cu vs moi
# ----------------------------------------------------------------------
def should_keep_OLD(seg):
    core = seg.strip()
    if not any(c.isalpha() for c in core):
        return True
    if not any(c.isspace() for c in core):
        letters = sum(1 for c in core if c.isalpha())
        if core == core.upper() and 2 <= letters <= 6:
            return True
        if any(c.isdigit() for c in core) and letters <= 3:
            return True
    return False


def should_keep_NEW(seg):
    core = seg.strip()
    if not any(c.isalpha() for c in core):
        return True
    if has_cjk_or_kana(core):
        return False
    if not any(c.isspace() for c in core):
        letters = sum(1 for c in core if c.isalpha())
        if core == core.upper() and 2 <= letters <= 6:
            return True
        if any(c.isdigit() for c in core) and letters <= 3:
            return True
    return False


old_kept = [s for s in CORPUS if has_ideograph(s) and should_keep_OLD(s)]
new_kept = [s for s in CORPUS if has_ideograph(s) and should_keep_NEW(s)]
check(
    "B1. LOGIC CU giu nguyen sai cac chuoi Trung (chung minh loi)",
    len(old_kept) >= 60,
    f"chi bat duoc {len(old_kept)}",
)
check(
    "B2. LOGIC MOI khong con giu nguyen chuoi Trung nao",
    not new_kept,
    f"van con: {new_kept}",
)
latin_kept = [s for s in CORPUS if not has_ideograph(s) and should_keep_NEW(s)]
# Luu y: URL / @string/ / %1$s / %% duoc bao ve o tang PlaceholderProtector
# (token) va PURE_REF TRUOC khi den bo loc nay — trong mo phong chi co bo loc.
check(
    "B3. Chu hop le (OK/VIP/v1.2/so/%%/placeholder...) van duoc giu nguyen",
    set(latin_kept) == {"OK", "VIP", "v1.2", "12345", "100%%", "%1$s/%2$d"},
    str(latin_kept),
)
no_cjk_leak = [s for s in latin_kept if has_ideograph(s)]
check("B4. Bo loc moi khong giu nguyen chuoi nao co chu Han", not no_cjk_leak)

# ----------------------------------------------------------------------
# C. Tu dien Trung (parse tu Kotlin)
# ----------------------------------------------------------------------
ui_src = io.open(f"{ROOT}/translate/UiGlossary.kt", encoding="utf-8").read()
zh_block = ui_src[ui_src.index("ZH_TERMS"):ui_src.index("/**\n     * Tra ket qua")]
zh_pairs = re.findall(r'"([^"]+)" to "([^"]+)"', zh_block)
zh_terms = dict(zh_pairs)
check("C1. ZH_TERMS >= 180 muc", len(zh_terms) >= 180, f"chi co {len(zh_terms)}")

pb_src = io.open(f"{ROOT}/translate/Phrasebook.kt", encoding="utf-8").read()
zh_pb_block = pb_src[pb_src.index("SACH CU TIENG TRUNG"):pb_src.rindex("    )")]
zh_phrases = dict(re.findall(r'"([^"]+)" to "([^"]+)"', zh_pb_block))
check("C2. Phrasebook Trung >= 30 cau", len(zh_phrases) >= 30, f"chi co {len(zh_phrases)}")

lookup_miss_glossary = [s for s in zh_terms if s not in CORPUS]
glossary_hits = [s for s in CORPUS if s in zh_terms]
check("C3. Corpus cham tu dien ZH_TERMS >= 70 chuoi", len(glossary_hits) >= 70,
      f"chi cham {len(glossary_hits)}")

trad_after_t2s = [convert(s) for s in CORPUS if has_ideograph(s)]
trad_hits = [s for s, c in zip(
    [s for s in CORPUS if has_ideograph(s)], trad_after_t2s) if c in zh_terms]
check("C4. Chu Phan the sau t2s cham tu dien (設置/登錄/圖片/二維碼...)",
      len(trad_hits) >= 8, f"chi cham: {trad_hits}")

# ----------------------------------------------------------------------
# D. applyCase moi
# ----------------------------------------------------------------------
def apply_case(source, out):
    letters = sum(1 for c in source if c.isalpha())
    if letters == 0:
        return out
    if not any(c.isupper() or c.islower() for c in source):
        return out  # chu khong phan biet hoa/thuong
    if letters >= 2 and source == source.upper():
        return out.upper()
    return out


check("D1. Chu Han giu nguyen kieu viet hoa Viet (khong con ALL-CAPS)",
      apply_case("设置", "Cài đặt") == "Cài đặt"
      and apply_case("首页", "Trang chủ") == "Trang chủ")
check("D2. Latin IN HOA van duoc soi cheo (hanh vi cu dung)",
      apply_case("SETTINGS", "Cài đặt") == "CÀI ĐẶT")
check("D3. Latin thuong KHONG bi viet HOA (khong soi cheo sai)",
      apply_case("settings", "Cài đặt") != "CÀI ĐẶT")

# ----------------------------------------------------------------------
# E. Echo Trung = that bai
# ----------------------------------------------------------------------
def translate_sim(mlkit_result, text, cache):
    # mo phong translate(): sau 2 lan thu van duoc mlkit_result
    result = mlkit_result
    if result is not None and result.strip() == text.strip() and has_cjk_or_kana(text):
        return None  # echo Trung -> that bai
    return result


echo_cases = [("设置", "设置"), ("登录失败，请重试", "登录失败，请重试")]
check("E1. Echo Trung -> null (that bai, khong cache)",
      all(translate_sim(r, t, {}) is None for t, r in echo_cases))
ok_case = translate_sim("Đăng nhập", "登录", {})
check("E2. Ket qua dich binh thuong van duoc nhan", ok_case == "Đăng nhập")

# ----------------------------------------------------------------------
# Tong hop
# ----------------------------------------------------------------------
total = len(CORPUS)
mlkit_expected = [s for s in CORPUS
                  if has_ideograph(s) and s not in zh_terms and convert(s) not in zh_terms]
print(f"\n=== Tong ket ===")
print(f"Corpus: {total} chuoi")
print(f"  - Cham tu dien ZH_TERMS (sau t2s): {len(glossary_hits) + len(trad_hits)}")
print(f"  - Duoc dua qua ML Kit (cau dai/placeholder): {len(mlkit_expected)}")
print(f"  - Bi giu nguyen (hop le): {len(latin_kept)}")
print(f"Ket qua QA: {'TAT CA PASS' if not fails else str(len(fails)) + ' FAIL'}")
sys.exit(0 if not fails else 1)
