package com.zai.apktranslator.translate

/**
 * Tu dien UI chuan + bo "tu nhien hoa" ket qua dich.
 *
 * ML Kit on-device la mo hinh nho dich tung doan roi rac nen cau van thuong
 * "may moc", dung tu khong theo quy tac giao dien Android (vi du "Settings"
 * ra "Thiet lap", "Not now" ra "Khong phai bay gio"...). Lop nay khac phuc:
 *
 *  1. TERMS — tu dien chinh xac (exact match, khong phan biet hoa/thuong)
 *     cho nhan UI pho bien. Ket qua la cach dien chuan dang dung trong ung
 *     dung Android tieng Viet; nhanh va on dinh hon ML Kit.
 *     Dau cau cuoi (… ! ? :) va kieu viet hoa cua ban goc duoc "soi cheo"
 *     sang ket qua ("SETTINGS" -> "CAI DAT", "Loading..." -> "Dang tai...").
 *  2. polish() — lam mem ket qua ML Kit cho doan dai hon:
 *      - giu lai dau cau cuoi giong ban goc
 *      - don khoang trang thua, bo dau cach truoc dau cau
 *      - "xoá" -> "xóa" (chuan chinh ta pho bien trong UI)
 *      - sua thuat ngu dich sai pho bien dua vao tu khoa trong ban goc
 *      - soi cheo kieu viet hoa (ban goc viet thuong -> viet thuong;
 *        ban goc IN HOA -> IN HOA; tranh ten rieng/ten hang)
 *
 * Tu dien chi ap dung cho doan ngan (<= 64 ky tu) va la EXACT match nen
 * khong the lam sai cau dai — cau dai van do ML Kit dich theo ngu canh.
 */
object UiGlossary {

    // ------------------------------------------------------------------
    // TU DIEN UI CHUAN (key = ban goc viet thuong, value = ket qua chuan)
    // ------------------------------------------------------------------
    private val TERMS: Map<String, String> = mapOf(
        // ----- Nut hanh dong chung -----
        "ok" to "OK", "yes" to "Có", "no" to "Không",
        "cancel" to "Hủy", "cancelled" to "Đã hủy", "canceled" to "Đã hủy",
        "confirm" to "Xác nhận", "confirmed" to "Đã xác nhận",
        "accept" to "Chấp nhận", "decline" to "Từ chối",
        "agree" to "Đồng ý", "disagree" to "Không đồng ý",
        "allow" to "Cho phép", "deny" to "Từ chối", "don't allow" to "Không cho phép",
        "save" to "Lưu", "saved" to "Đã lưu", "saving" to "Đang lưu",
        "save changes" to "Lưu thay đổi", "discard" to "Loại bỏ",
        "delete" to "Xóa", "deleted" to "Đã xóa", "delete all" to "Xóa tất cả",
        "remove" to "Gỡ bỏ", "removed" to "Đã gỡ bỏ", "remove all" to "Gỡ bỏ tất cả",
        "edit" to "Chỉnh sửa", "edited" to "Đã chỉnh sửa", "rename" to "Đổi tên",
        "copy" to "Sao chép", "copied" to "Đã sao chép", "paste" to "Dán", "cut" to "Cắt",
        "undo" to "Hoàn tác", "redo" to "Làm lại",
        "retry" to "Thử lại", "try again" to "Thử lại",
        "please try again" to "Vui lòng thử lại",
        "skip" to "Bỏ qua", "skip ad" to "Bỏ qua quảng cáo",
        "next" to "Tiếp theo", "previous" to "Trước đó", "back" to "Quay lại",
        "go back" to "Quay lại", "continue" to "Tiếp tục",
        "done" to "Xong", "finish" to "Hoàn thành", "finished" to "Đã hoàn thành",
        "start" to "Bắt đầu", "start now" to "Bắt đầu ngay", "get started" to "Bắt đầu ngay",
        "stop" to "Dừng", "pause" to "Tạm dừng", "resume" to "Tiếp tục", "play" to "Phát",
        "close" to "Đóng", "open" to "Mở", "exit" to "Thoát", "apply" to "Áp dụng",
        "select" to "Chọn", "select all" to "Chọn tất cả", "choose" to "Chọn",
        "add" to "Thêm", "added" to "Đã thêm", "create" to "Tạo", "new" to "Mới",
        "update" to "Cập nhật", "updated" to "Đã cập nhật",
        "install" to "Cài đặt", "uninstall" to "Gỡ cài đặt",
        "download" to "Tải xuống", "downloaded" to "Đã tải xuống",
        "downloading" to "Đang tải xuống", "upload" to "Tải lên", "uploading" to "Đang tải lên",
        "refresh" to "Làm mới", "reload" to "Tải lại",
        "sync" to "Đồng bộ", "syncing" to "Đang đồng bộ",
        "search" to "Tìm kiếm", "searching" to "Đang tìm kiếm",
        "filter" to "Bộ lọc", "filters" to "Bộ lọc", "sort" to "Sắp xếp",
        "share" to "Chia sẻ", "shared" to "Đã chia sẻ", "send" to "Gửi", "sent" to "Đã gửi",
        "reply" to "Trả lời", "forward" to "Chuyển tiếp",
        "not now" to "Để sau", "later" to "Để sau", "got it" to "Đã hiểu",
        "understood" to "Đã hiểu", "i understand" to "Tôi hiểu",
        "learn more" to "Tìm hiểu thêm", "read more" to "Đọc thêm",
        "see more" to "Xem thêm", "see all" to "Xem tất cả", "view all" to "Xem tất cả",
        "show more" to "Hiển thị thêm", "show less" to "Hiển thị ít hơn",
        "expand" to "Mở rộng", "collapse" to "Thu gọn",
        "preview" to "Xem trước", "view" to "Xem", "more" to "Thêm",
        "clear" to "Xóa", "clear all" to "Xóa tất cả",
        "clear cache" to "Xóa bộ nhớ đệm", "clear data" to "Xóa dữ liệu",
        "reset" to "Đặt lại", "restore" to "Khôi phục", "backup" to "Sao lưu",
        "import" to "Nhập", "export" to "Xuất",
        "enable" to "Bật", "disable" to "Tắt", "turn on" to "Bật", "turn off" to "Tắt",
        "on" to "Bật", "off" to "Tắt",
        "auto" to "Tự động", "automatic" to "Tự động", "manual" to "Thủ công",
        "custom" to "Tùy chỉnh", "default" to "Mặc định", "none" to "Không có",
        "all" to "Tất cả", "recommended" to "Đề xuất", "optional" to "Tùy chọn",
        "required" to "Bắt buộc", "warning" to "Cảnh báo", "notice" to "Lưu ý",
        "tip" to "Mẹo", "tips" to "Mẹo", "note" to "Ghi chú", "important" to "Quan trọng",
        "example" to "Ví dụ", "details" to "Chi tiết", "detail" to "Chi tiết",
        "info" to "Thông tin", "options" to "Tùy chọn",
        "settings" to "Cài đặt", "setting" to "Cài đặt", "preferences" to "Tùy chọn",
        "advanced" to "Nâng cao", "general" to "Chung",
        "help" to "Trợ giúp", "feedback" to "Phản hồi", "support" to "Hỗ trợ",
        "about" to "Giới thiệu", "report" to "Báo cáo", "reported" to "Đã báo cáo",
        "block" to "Chặn", "blocked" to "Đã chặn", "unblock" to "Bỏ chặn",
        "invite" to "Mời", "invite friends" to "Mời bạn bè", "join" to "Tham gia",
        "leave" to "Rời khỏi", "edit profile" to "Chỉnh sửa trang cá nhân",

        // ----- Tai khoan / dang nhap -----
        "home" to "Trang chủ", "profile" to "Trang cá nhân",
        "account" to "Tài khoản", "accounts" to "Tài khoản",
        "my account" to "Tài khoản của tôi",
        "log in" to "Đăng nhập", "login" to "Đăng nhập", "sign in" to "Đăng nhập",
        "sign up" to "Đăng ký", "register" to "Đăng ký",
        "log out" to "Đăng xuất", "logout" to "Đăng xuất", "sign out" to "Đăng xuất",
        "email" to "Email", "password" to "Mật khẩu", "username" to "Tên người dùng",
        "phone number" to "Số điện thoại", "phone" to "Điện thoại",
        "forgot password" to "Quên mật khẩu", "reset password" to "Đặt lại mật khẩu",
        "change password" to "Đổi mật khẩu", "confirm password" to "Xác nhận mật khẩu",
        "verification code" to "Mã xác minh", "verify" to "Xác minh",
        "verified" to "Đã xác minh", "resend" to "Gửi lại", "resend code" to "Gửi lại mã",
        "remember me" to "Ghi nhớ đăng nhập",
        "nickname" to "Biệt danh", "bio" to "Tiểu sử", "avatar" to "Ảnh đại diện",
        "gender" to "Giới tính", "male" to "Nam", "female" to "Nữ", "birthday" to "Ngày sinh",
        "guest" to "Khách", "user" to "Người dùng", "users" to "Người dùng",
        "creator" to "Nhà sáng tạo", "creators" to "Nhà sáng tạo", "author" to "Tác giả",
        "member" to "Thành viên", "members" to "Thành viên",
        "team" to "Nhóm", "group" to "Nhóm", "community" to "Cộng đồng",
        "friends" to "Bạn bè", "follow" to "Theo dõi", "following" to "Đang theo dõi",
        "followers" to "Người theo dõi", "follower" to "Người theo dõi",
        "unfollow" to "Bỏ theo dõi", "followed" to "Đã theo dõi", "fans" to "Người hâm mộ",
        "online" to "Trực tuyến", "offline" to "Ngoại tuyến",
        "subscribe" to "Đăng ký", "subscribers" to "Người đăng ký",
        "unsubscribe" to "Hủy đăng ký", "channel" to "Kênh",
        "link" to "Liên kết", "website" to "Trang web", "location" to "Vị trí",
        "address" to "Địa chỉ", "language" to "Ngôn ngữ", "region" to "Khu vực",

        // ----- Mạng xã hội / video -----
        "like" to "Thích", "likes" to "Lượt thích", "dislike" to "Không thích",
        "comment" to "Bình luận", "comments" to "Bình luận",
        "share video" to "Chia sẻ video", "views" to "Lượt xem",
        "shares" to "Lượt chia sẻ", "favorites" to "Yêu thích", "favorite" to "Yêu thích",
        "history" to "Lịch sử", "watch history" to "Lịch sử xem",
        "search history" to "Lịch sử tìm kiếm",
        "trending" to "Thịnh hành", "popular" to "Phổ biến", "for you" to "Dành cho bạn",
        "discover" to "Khám phá", "explore" to "Khám phá", "feed" to "Bảng tin",
        "live" to "Trực tiếp", "livestream" to "Phát trực tiếp",
        "live stream" to "Phát trực tiếp", "stream" to "Phát trực tuyến",
        "watch" to "Xem", "watch now" to "Xem ngay", "watch later" to "Xem sau",
        "autoplay" to "Tự động phát", "replay" to "Phát lại", "repeat" to "Lặp lại",
        "loop" to "Lặp lại", "shuffle" to "Phát ngẫu nhiên",
        "playlist" to "Danh sách phát", "music" to "Nhạc", "song" to "Bài hát",
        "songs" to "Bài hát", "sound" to "Âm thanh", "sounds" to "Âm thanh",
        "audio" to "Âm thanh", "voice" to "Giọng nói", "volume" to "Âm lượng",
        "mute" to "Tắt tiếng", "unmute" to "Bật tiếng", "vibrate" to "Rung",
        "lyrics" to "Lời bài hát", "artist" to "Nghệ sĩ", "album" to "Album",
        "video" to "Video", "videos" to "Video", "photo" to "Ảnh", "photos" to "Ảnh",
        "image" to "Hình ảnh", "images" to "Hình ảnh", "gallery" to "Thư viện",
        "camera" to "Máy ảnh", "record" to "Quay", "recording" to "Đang quay",
        "screenshot" to "Ảnh chụp màn hình",
        "fullscreen" to "Toàn màn hình", "full screen" to "Toàn màn hình",
        "zoom in" to "Phóng to", "zoom out" to "Thu nhỏ", "rotate" to "Xoay",
        "crop" to "Cắt", "trim" to "Cắt", "merge" to "Gộp", "split" to "Tách",
        "duplicate" to "Nhân bản", "blur" to "Làm mờ", "brightness" to "Độ sáng",
        "contrast" to "Độ tương phản", "saturation" to "Độ bão hòa", "opacity" to "Độ mờ",
        "beauty" to "Làm đẹp", "effect" to "Hiệu ứng", "effects" to "Hiệu ứng",
        "sticker" to "Nhãn dán", "stickers" to "Nhãn dán", "emoji" to "Emoji", "gif" to "GIF",
        "text" to "Văn bản", "font" to "Phông chữ", "font size" to "Cỡ chữ",
        "color" to "Màu sắc", "colors" to "Màu sắc", "background" to "Nền",
        "theme" to "Chủ đề", "dark mode" to "Chế độ tối", "light mode" to "Chế độ sáng",
        "display" to "Hiển thị", "appearance" to "Giao diện", "layout" to "Bố cục",
        "quality" to "Chất lượng", "speed" to "Tốc độ", "timer" to "Hẹn giờ",
        "flash" to "Đèn flash", "flip" to "Lật", "duration" to "Thời lượng",
        "caption" to "Chú thích", "description" to "Mô tả", "title" to "Tiêu đề",
        "hashtag" to "Hashtag", "hashtags" to "Hashtag", "mention" to "Nhắc đến",
        "mentions" to "Nhắc đến", "draft" to "Bản nháp", "drafts" to "Bản nháp",
        "post" to "Đăng", "posted" to "Đã đăng", "upload video" to "Tải video lên",
        "download video" to "Tải video xuống", "save video" to "Lưu video",
        "save to device" to "Lưu vào thiết bị",
        "duet" to "Duet", "stitch" to "Stitch", "story" to "Story", "stories" to "Stories",
        "reels" to "Reels", "shorts" to "Shorts",
        "message" to "Tin nhắn", "messages" to "Tin nhắn", "inbox" to "Hộp thư",
        "chat" to "Trò chuyện",
        "notification" to "Thông báo", "notifications" to "Thông báo",
        "push notifications" to "Thông báo đẩy", "do not disturb" to "Không làm phiền",
        "schedule" to "Lên lịch", "calendar" to "Lịch", "reminder" to "Nhắc nhở",
        "alarm" to "Báo thức",

        // ----- He thong -----
        "device" to "Thiết bị", "storage" to "Bộ nhớ", "memory" to "Bộ nhớ",
        "cache" to "Bộ nhớ đệm", "data" to "Dữ liệu", "battery" to "Pin",
        "charging" to "Đang sạc", "performance" to "Hiệu suất", "network" to "Mạng",
        "wifi" to "Wi-Fi", "wi-fi" to "Wi-Fi", "bluetooth" to "Bluetooth",
        "permission" to "Quyền", "permissions" to "Quyền",
        "privacy" to "Quyền riêng tư", "security" to "Bảo mật", "version" to "Phiên bản",
        "system" to "Hệ thống", "developer options" to "Tùy chọn nhà phát triển",
        "keyboard" to "Bàn phím", "translate" to "Dịch", "translation" to "Bản dịch",
        "dictionary" to "Từ điển", "file" to "Tệp", "folder" to "Thư mục",
        "size" to "Kích thước", "name" to "Tên", "type" to "Loại", "item" to "Mục",
        "items" to "Mục", "page" to "Trang", "category" to "Danh mục",
        "total" to "Tổng cộng", "result" to "Kết quả", "results" to "Kết quả",

        // ----- Mua sam / phan thuong -----
        "free" to "Miễn phí", "price" to "Giá", "buy" to "Mua", "purchase" to "Mua",
        "payment" to "Thanh toán", "pay" to "Thanh toán", "cart" to "Giỏ hàng",
        "checkout" to "Thanh toán", "discount" to "Giảm giá", "coupon" to "Mã giảm giá",
        "voucher" to "Voucher", "coins" to "Xu", "points" to "Điểm", "wallet" to "Ví",
        "balance" to "Số dư", "recharge" to "Nạp tiền", "top up" to "Nạp tiền",
        "withdraw" to "Rút tiền", "transaction" to "Giao dịch", "refund" to "Hoàn tiền",
        "shipping" to "Giao hàng", "delivery" to "Giao hàng", "gift" to "Quà tặng",
        "reward" to "Phần thưởng", "bonus" to "Thưởng", "level" to "Cấp độ",
        "rank" to "Xếp hạng", "score" to "Điểm số", "badge" to "Huy hiệu",
        "check in" to "Điểm danh", "check-in" to "Điểm danh",
        "daily" to "Hàng ngày", "weekly" to "Hàng tuần", "monthly" to "Hàng tháng",
        "yearly" to "Hàng năm", "task" to "Nhiệm vụ", "challenge" to "Thử thách",
        "event" to "Sự kiện", "achievement" to "Thành tựu", "streak" to "Chuỗi ngày",

        // ----- Thoi gian -----
        "today" to "Hôm nay", "yesterday" to "Hôm qua", "tomorrow" to "Ngày mai",
        "now" to "Bây giờ", "date" to "Ngày", "time" to "Thời gian",

        // ----- Trang thai / loi -----
        "error" to "Lỗi", "failed" to "Thất bại", "success" to "Thành công",
        "successful" to "Thành công", "succeeded" to "Thành công",
        "loading" to "Đang tải", "please wait" to "Vui lòng đợi",
        "no data" to "Không có dữ liệu", "no results" to "Không có kết quả",
        "no results found" to "Không tìm thấy kết quả nào", "not found" to "Không tìm thấy",
        "empty" to "Trống", "unavailable" to "Không khả dụng",
        "not available" to "Không khả dụng", "coming soon" to "Sắp ra mắt",
        "an error occurred" to "Đã xảy ra lỗi", "something went wrong" to "Đã xảy ra lỗi",
        "unknown error" to "Lỗi không xác định", "network error" to "Lỗi mạng",
        "no internet connection" to "Không có kết nối Internet",
        "no network connection" to "Không có kết nối mạng", "connection lost" to "Mất kết nối",
        "timeout" to "Hết thời gian chờ", "timed out" to "Hết thời gian chờ",
        "connected" to "Đã kết nối", "connecting" to "Đang kết nối",
        "disconnected" to "Đã ngắt kết nối", "invalid" to "Không hợp lệ",
        "invalid email address" to "Địa chỉ email không hợp lệ",
        "incorrect password" to "Mật khẩu không đúng", "wrong password" to "Sai mật khẩu",
        "session expired" to "Phiên đã hết hạn", "permission denied" to "Quyền bị từ chối",
        "access denied" to "Truy cập bị từ chối", "open settings" to "Mở cài đặt",
        "go to settings" to "Đi tới cài đặt",

        // ----- Hoi thoai / loi nhac -----
        "are you sure" to "Bạn có chắc không",
        "are you sure you want to delete" to "Bạn có chắc chắn muốn xóa không",
        "are you sure you want to delete this" to "Bạn có chắc chắn muốn xóa mục này không",
        "are you sure you want to cancel" to "Bạn có chắc chắn muốn hủy không",
        "are you sure you want to exit" to "Bạn có chắc chắn muốn thoát không",
        "are you sure you want to log out" to "Bạn có chắc chắn muốn đăng xuất không",
        "are you sure you want to continue" to "Bạn có chắc chắn muốn tiếp tục không",
        "do you want to continue" to "Bạn có muốn tiếp tục không",
        "do you want to delete this" to "Bạn có muốn xóa mục này không",
        "this cannot be undone" to "Hành động này không thể hoàn tác",
        "this action cannot be undone" to "Hành động này không thể hoàn tác",
        "welcome" to "Chào mừng", "welcome back" to "Chào mừng trở lại",
        "thank you" to "Cảm ơn", "thanks" to "Cảm ơn", "congratulations" to "Chúc mừng",
        "sorry" to "Xin lỗi", "oops" to "Oops",
        "tap to start" to "Chạm để bắt đầu", "tap to continue" to "Chạm để tiếp tục",
        "tap here" to "Chạm vào đây", "click here" to "Nhấp vào đây",
        "swipe up" to "Vuốt lên", "swipe to continue" to "Vuốt để tiếp tục",
        "press and hold" to "Nhấn và giữ", "long press" to "Nhấn giữ",
        "hold to record" to "Nhấn giữ để quay", "double tap" to "Chạm hai lần",
        "pull down to refresh" to "Kéo xuống để làm mới", "release to refresh" to "Thả để làm mới"
    )

    // Tu rieng / ten hang — khong viet thuong ky tu dau khi ban goc viet thuong
    private val PROPER_NOUNS = hashSetOf(
        "ok", "hd", "usb", "vpn", "pin", "otp", "id", "url", "uri", "pdf", "gif",
        "qr", "sms", "wifi", "wi-fi", "gps", "sdk", "apk", "ai", "dm", "faq",
        "sim", "led", "nfc", "cpu", "gpu", "ram", "http", "https", "html", "json",
        "xml", "mp3", "mp4", "png", "jpg", "jpeg", "4k", "8k", "1080p", "720p",
        "duet", "stitch", "reels", "shorts", "story", "stories", "hashtag",
        "emoji", "meme", "vip", "pro", "beta", "oops", "tiktok", "youtube",
        "google", "facebook", "instagram", "twitter", "gmail", "android", "ios",
        "apple", "iphone", "ipad", "x"
    )

    private val MAX_LEN = 64

    // Dau cau cuoi: ... / … / 1 ky tu ! ? : ; , .
    private val TRAILING_PUNCT = Regex("(…|\\.{3}|[!?:;,.])$")
    // Nháy boc dau-cuoi doan van ban
    private val QUOTE_CHARS = "\"'“”‘’«»"
    // Trat tuon cua ban dich ML Kit
    private val SPACE_BEFORE_PUNCT = Regex("\\s+([,.!?;:…])")
    private val MULTI_SPACE = Regex("[\\u00A0\\u2007\\u202F \\t]{2,}")
    private val SPACE_IN_PARENS_OPEN = Regex("\\(\\s+")
    private val SPACE_IN_PARENS_CLOSE = Regex("\\s+\\)")

    // Thuat ngu dich sai pho bien: tu khoa trong ban goc -> (loi dich, ket qua chuan)
    private val PAIR_FIXES = listOf(
        Triple("settings", Regex("(?i)\\bthiết (?:lập|đặt)\\b"), "cài đặt"),
        Triple("storage", Regex("(?i)\\bkho lưu trữ\\b"), "bộ nhớ"),
        Triple("network", Regex("(?i)\\bmạng lưới\\b"), "mạng"),
        Triple("search", Regex("(?i)\\btra cứu\\b"), "tìm kiếm"),
        Triple("privacy", Regex("(?i)\\bsự riêng tư\\b"), "quyền riêng tư")
    )

    /**
     * Tra ket qua chuan neu [core] la 1 nhan UI co trong tu dien (da xu ly
     * dau cau cuoi + kieu viet hoa). Tra ve null neu khong co trong tu dien.
     */
    fun lookup(core: String): String? {
        if (core.length > MAX_LEN) return null
        // Tach nhay boc dau/cuoi: "Settings" -> Settings
        var start = 0
        var end = core.length
        while (end - start >= 2 && core[start] in QUOTE_CHARS && core[start] == core[end - 1]) {
            start++; end--
        }
        val inner = core.substring(start, end).trim()
        if (inner.isEmpty()) return null

        val m = TRAILING_PUNCT.find(inner)
        val punct = m?.value ?: ""
        val stem = if (m != null) inner.substring(0, m.range.first).trim() else inner

        val value = TERMS[stem.lowercase().replace('\u2019', '\'')] ?: return null
        return applyCase(inner, value + punct)
    }

    /**
     * Lam mem ket qua dich ML Kit: chuan hoa dau cau, khoang trang, thuat
     * ngu va kieu viet hoa theo ban goc.
     */
    fun polish(source: String, translated: String): String {
        var out = translated.trim()
        if (out.isEmpty() || out == "null") return translated

        // 1. Sua thuat ngu pho bien dua vao tu khoa trong ban goc
        val lower = source.lowercase()
        for ((kw, wrong, fixed) in PAIR_FIXES) {
            if (lower.contains(kw)) out = wrong.replace(out) { mm -> preserveCase(mm.value, fixed) }
        }

        // 2. Chuan chinh ta Viet: "xoá" -> "xóa"
        out = out.replace("XOÁ", "XÓA").replace("Xoá", "Xóa").replace("xoá", "xóa")

        // 3. Trat tuon: don khoang trang, bo dau cach truoc dau cau / trong ngoac
        out = out.replace(SPACE_BEFORE_PUNCT, "$1")
        out = out.replace(MULTI_SPACE, " ")
        out = out.replace(SPACE_IN_PARENS_OPEN, "(").replace(SPACE_IN_PARENS_CLOSE, ")")
        out = out.trim()

        // 4. Soi cheo dau cau cuoi + kieu viet hoa tu ban goc
        out = mirrorTrailingPunct(source, out)
        out = applyCase(source, out)
        return out
    }

    /** Doan goc ket bang dau nao thi ket qua ket bang dau do (…, ..., !, ?...). */
    private fun mirrorTrailingPunct(source: String, out: String): String {
        val s = TRAILING_PUNCT.find(source)?.value
        val o = TRAILING_PUNCT.find(out)?.value
        if (s == o) return out
        val body = if (o != null) out.substring(0, out.length - o.length).trimEnd() else out
        return body + (s ?: "")
    }

    /** Soi cheo kieu viet hoa cua ban goc sang ket qua. */
    private fun applyCase(source: String, out: String): String {
        val letters = source.count { it.isLetter() }
        // Ban goc IN HOA -> ket qua IN HOA (tieu de muc trong app)
        if (letters >= 2 && source == source.uppercase()) return out.uppercase()
        // Ban goc viet thuong -> viet thuong tu dau (tranh ten rieng / viet tat)
        val srcFirst = source.firstOrNull { it.isLetter() }
        if (srcFirst != null && srcFirst.isLowerCase()) {
            val wm = Regex("\\p{L}+").find(out) ?: return out
            val w = wm.value
            if (!w.all { it.isUpperCase() } && w.lowercase() !in PROPER_NOUNS) {
                // Kiem tra ca "dau" den khoang trang dau tien (bat ca Wi-Fi,
                // MP4, QR-Code... vi \\p{L} khong gom dau gach noi)
                val headEnd = out.indexOfFirst { it.isWhitespace() }
                    .let { if (it < 0) out.length else it }
                if (out.substring(0, headEnd).lowercase() !in PROPER_NOUNS) {
                    return out.replaceRange(wm.range, w.replaceFirstChar { it.lowercaseChar() })
                }
            }
        }
        return out
    }

    private fun preserveCase(matched: String, replacement: String): String {
        val firstLetter = matched.firstOrNull { it.isLetter() }
        return if (firstLetter != null && firstLetter.isUpperCase()) {
            replacement.replaceFirstChar { it.uppercaseChar() }
        } else {
            replacement
        }
    }
}
