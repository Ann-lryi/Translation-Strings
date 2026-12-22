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
        "swipe left" to "Vuốt sang trái", "swipe right" to "Vuốt sang phải",
        "swipe down" to "Vuốt xuống", "tap to view" to "Chạm để xem",
        "tap to play" to "Chạm để phát", "double tap to like" to "Chạm hai lần để thích",
        "hold to talk" to "Nhấn giữ để nói",

        // ----- v1.3.0: Dang nhap / tai khoan -----
        "create account" to "Tạo tài khoản", "create new account" to "Tạo tài khoản mới",
        "already have an account" to "Đã có tài khoản",
        "don't have an account" to "Chưa có tài khoản",
        "log in to continue" to "Đăng nhập để tiếp tục",
        "sign in to continue" to "Đăng nhập để tiếp tục",
        "log in with google" to "Đăng nhập bằng Google",
        "log in with facebook" to "Đăng nhập bằng Facebook",
        "continue with google" to "Tiếp tục với Google",
        "continue with facebook" to "Tiếp tục với Facebook",
        "skip for now" to "Bỏ qua bây giờ",
        "add account" to "Thêm tài khoản", "switch account" to "Chuyển tài khoản",
        "manage account" to "Quản lý tài khoản", "delete account" to "Xóa tài khoản",
        "verify your account" to "Xác minh tài khoản của bạn",
        "verify your phone number" to "Xác minh số điện thoại của bạn",
        "enter your phone number" to "Nhập số điện thoại của bạn",
        "enter your email" to "Nhập email của bạn",
        "enter your name" to "Nhập tên của bạn",
        "enter your age" to "Nhập tuổi của bạn",
        "enter the code" to "Nhập mã", "enter code" to "Nhập mã",
        "invalid code" to "Mã không hợp lệ",
        "invalid phone number" to "Số điện thoại không hợp lệ",
        "invalid username" to "Tên người dùng không hợp lệ",
        "username already exists" to "Tên người dùng đã tồn tại",
        "email already exists" to "Email đã tồn tại",
        "account not found" to "Không tìm thấy tài khoản",
        "account suspended" to "Tài khoản bị đình chỉ",
        "account banned" to "Tài khoản bị khóa",
        "change" to "Thay đổi", "changed" to "Đã thay đổi",
        "change photo" to "Đổi ảnh", "change avatar" to "Đổi ảnh đại diện",
        "change phone number" to "Đổi số điện thoại", "change email" to "Đổi email",
        "change language" to "Đổi ngôn ngữ",
        "confirm changes" to "Xác nhận thay đổi", "changes saved" to "Đã lưu thay đổi",
        "not saved" to "Chưa lưu", "unsaved changes" to "Thay đổi chưa lưu",
        "discard changes" to "Loại bỏ thay đổi", "keep changes" to "Giữ thay đổi",
        "exit without saving" to "Thoát mà không lưu", "save and exit" to "Lưu và thoát",

        // ----- v1.3.0: Tin nhan / tuong tac -----
        "delete this message" to "Xóa tin nhắn này", "delete this photo" to "Xóa ảnh này",
        "delete this video" to "Xóa video này", "delete this comment" to "Xóa bình luận này",
        "delete this file" to "Xóa tệp này", "delete this post" to "Xóa bài đăng này",
        "new message" to "Tin nhắn mới", "new follower" to "Người theo dõi mới",
        "typing" to "Đang nhập", "last seen" to "Hoạt động lần cuối",
        "unread" to "Chưa đọc", "read" to "Đã đọc",
        "mark as read" to "Đánh dấu đã đọc",
        "mark all as read" to "Đánh dấu tất cả đã đọc",
        "archive" to "Lưu trữ", "archived" to "Đã lưu trữ", "unarchive" to "Bỏ lưu trữ",
        "pin" to "Ghim", "pinned" to "Đã ghim", "unpin" to "Bỏ ghim",
        "mute notifications" to "Tắt thông báo",
        "hide" to "Ẩn", "hidden" to "Đã ẩn", "show" to "Hiển thị",
        "block user" to "Chặn người dùng", "report user" to "Báo cáo người dùng",
        "report spam" to "Báo cáo spam", "report abuse" to "Báo cáo lạm dụng",
        "add friend" to "Thêm bạn", "add friends" to "Thêm bạn bè",
        "my friends" to "Bạn của tôi", "friend request" to "Lời mời kết bạn",
        "accept request" to "Chấp nhận lời mời", "nearby" to "Gần đây",
        "people you may know" to "Người bạn có thể biết",
        "suggest" to "Gợi ý", "suggestions" to "Gợi ý",
        "search users" to "Tìm người dùng", "search videos" to "Tìm video",
        "recent searches" to "Tìm kiếm gần đây", "explore more" to "Khám phá thêm",
        "copy link" to "Sao chép liên kết", "copy code" to "Sao chép mã",
        "share link" to "Chia sẻ liên kết", "open link" to "Mở liên kết",
        "open in browser" to "Mở bằng trình duyệt", "open with" to "Mở bằng",

        // ----- v1.3.0: Media / video -----
        "select photo" to "Chọn ảnh", "select video" to "Chọn video", "select file" to "Chọn tệp",
        "take photo" to "Chụp ảnh", "take a photo" to "Chụp ảnh", "take picture" to "Chụp ảnh",
        "choose photo" to "Chọn ảnh", "choose from gallery" to "Chọn từ thư viện",
        "add photo" to "Thêm ảnh", "add video" to "Thêm video",
        "upload photo" to "Tải ảnh lên", "upload photos" to "Tải ảnh lên",
        "next video" to "Video tiếp theo", "previous video" to "Video trước đó",
        "next episode" to "Tập tiếp theo", "previous episode" to "Tập trước đó",
        "episode" to "Tập", "season" to "Phần", "trailer" to "Trailer",
        "turn off comments" to "Tắt bình luận", "hide comments" to "Ẩn bình luận",
        "save offline" to "Lưu để xem offline", "data saver" to "Tiết kiệm dữ liệu",
        "allow notifications" to "Cho phép thông báo",
        "turn on notifications" to "Bật thông báo",
        "notification settings" to "Cài đặt thông báo",
        "ringtone" to "Nhạc chuông", "screenshots" to "Ảnh chụp màn hình",
        "app settings" to "Cài đặt ứng dụng", "account settings" to "Cài đặt tài khoản",
        "app info" to "Thông tin ứng dụng", "app version" to "Phiên bản ứng dụng",
        "check for updates" to "Kiểm tra cập nhật", "check update" to "Kiểm tra cập nhật",
        "new version available" to "Có phiên bản mới", "update available" to "Có bản cập nhật",
        "update now" to "Cập nhật ngay", "install app" to "Cài đặt ứng dụng",
        "open app" to "Mở ứng dụng", "launch" to "Khởi chạy",
        "select language" to "Chọn ngôn ngữ", "select country" to "Chọn quốc gia",
        "select date" to "Chọn ngày", "select time" to "Chọn giờ",

        // ----- v1.3.0: Quyen truy cap -----
        "allow access" to "Cho phép truy cập", "grant access" to "Cấp quyền truy cập",
        "camera permission" to "Quyền máy ảnh", "storage permission" to "Quyền bộ nhớ",
        "microphone" to "Micro", "microphone permission" to "Quyền micro",
        "location permission" to "Quyền vị trí", "contacts" to "Danh bạ",
        "enable camera" to "Bật máy ảnh", "enable location" to "Bật vị trí",

        // ----- v1.3.0: Mua sam / thanh toan -----
        "rate us" to "Đánh giá chúng tôi", "rate this app" to "Đánh giá ứng dụng",
        "leave a review" to "Viết đánh giá", "contact us" to "Liên hệ chúng tôi",
        "contact support" to "Liên hệ hỗ trợ", "send feedback" to "Gửi phản hồi",
        "follow us" to "Theo dõi chúng tôi",
        "subscribe now" to "Đăng ký ngay", "upgrade" to "Nâng cấp",
        "upgrade to pro" to "Nâng cấp lên Pro", "premium" to "Cao cấp",
        "go premium" to "Nâng cấp Premium", "free trial" to "Dùng thử miễn phí",
        "start free trial" to "Dùng thử miễn phí", "restore purchases" to "Khôi phục giao dịch mua",
        "buy now" to "Mua ngay", "order now" to "Đặt hàng ngay",
        "add to cart" to "Thêm vào giỏ", "view cart" to "Xem giỏ hàng",
        "order" to "Đặt hàng", "orders" to "Đơn hàng", "my orders" to "Đơn hàng của tôi",
        "order details" to "Chi tiết đơn hàng", "track order" to "Theo dõi đơn hàng",
        "cancel order" to "Hủy đơn hàng", "products" to "Sản phẩm", "product" to "Sản phẩm",
        "product details" to "Chi tiết sản phẩm", "in stock" to "Còn hàng",
        "out of stock" to "Hết hàng", "on sale" to "Đang giảm giá", "sold out" to "Hết hàng",
        "shop now" to "Mua sắm ngay", "wishlist" to "Danh sách yêu thích",
        "add to wishlist" to "Thêm vào yêu thích",
        "reviews" to "Đánh giá", "review" to "Đánh giá", "write a review" to "Viết đánh giá",
        "rating" to "Xếp hạng", "ratings" to "Xếp hạng", "sold" to "Đã bán",
        "featured" to "Nổi bật", "recommended for you" to "Gợi ý cho bạn",
        "hot" to "Hot", "top" to "Hàng đầu", "latest" to "Mới nhất",
        "categories" to "Danh mục", "all categories" to "Tất cả danh mục",
        "brands" to "Thương hiệu", "brand" to "Thương hiệu",
        "store" to "Cửa hàng", "stores" to "Cửa hàng", "shop" to "Cửa hàng",
        "seller" to "Người bán", "buyers" to "Người mua", "quantity" to "Số lượng",
        "weight" to "Khối lượng", "height" to "Chiều cao", "width" to "Chiều rộng",
        "length" to "Chiều dài", "material" to "Chất liệu", "warranty" to "Bảo hành",
        "return" to "Trả hàng", "returns" to "Trả hàng", "return policy" to "Chính sách trả hàng",
        "free shipping" to "Miễn phí giao hàng", "fast delivery" to "Giao hàng nhanh",
        "delivery address" to "Địa chỉ giao hàng", "shipping address" to "Địa chỉ giao hàng",
        "payment method" to "Phương thức thanh toán", "credit card" to "Thẻ tín dụng",
        "bank" to "Ngân hàng", "bank account" to "Tài khoản ngân hàng",
        "tax" to "Thuế", "subtotal" to "Tạm tính", "total price" to "Tổng tiền",
        "discount code" to "Mã giảm giá", "apply coupon" to "Áp dụng mã giảm giá",
        "apply code" to "Áp dụng mã", "expired" to "Đã hết hạn",
        "insufficient balance" to "Số dư không đủ", "not enough coins" to "Không đủ xu",
        "payment failed" to "Thanh toán thất bại", "payment successful" to "Thanh toán thành công",

        // ----- v1.3.0: Thoi gian -----
        "just now" to "Vừa xong", "week" to "Tuần", "weeks" to "Tuần",
        "month" to "Tháng", "months" to "Tháng", "year" to "Năm", "years" to "Năm",
        "hour" to "Giờ", "hours" to "Giờ", "minute" to "Phút", "minutes" to "Phút",
        "second" to "Giây", "seconds" to "Giây",
        "morning" to "Buổi sáng", "afternoon" to "Buổi chiều", "evening" to "Buổi tối",
        "good morning" to "Chào buổi sáng", "good afternoon" to "Chào buổi chiều",
        "good evening" to "Chào buổi tối", "good night" to "Chúc ngủ ngon",
        "monday" to "Thứ Hai", "tuesday" to "Thứ Ba", "wednesday" to "Thứ Tư",
        "thursday" to "Thứ Năm", "friday" to "Thứ Sáu", "saturday" to "Thứ Bảy",
        "sunday" to "Chủ Nhật",

        // ----- v1.3.0: Loi / ket noi -----
        "failed to load" to "Không thể tải", "failed to load data" to "Không thể tải dữ liệu",
        "load failed" to "Tải thất bại", "network unavailable" to "Mạng không khả dụng",
        "please check your connection" to "Vui lòng kiểm tra kết nối của bạn",
        "check your internet connection" to "Kiểm tra kết nối Internet của bạn",
        "check your connection and try again" to "Kiểm tra kết nối và thử lại",
        "connection timed out" to "Kết nối đã hết thời gian chờ",
        "server error" to "Lỗi máy chủ", "try again later" to "Thử lại sau",
        "please try again later" to "Vui lòng thử lại sau",
        "no connection" to "Không có kết nối", "you are offline" to "Bạn đang ngoại tuyến",
        "connect to internet" to "Kết nối Internet",
        "upload failed" to "Tải lên thất bại", "download failed" to "Tải xuống thất bại",
        "file too large" to "Tệp quá lớn", "file not found" to "Không tìm thấy tệp",
        "file format not supported" to "Định dạng tệp không được hỗ trợ",

        // ----- v1.3.0: Dieu khoan / khac -----
        "terms of service" to "Điều khoản dịch vụ",
        "terms and conditions" to "Điều khoản và điều kiện",
        "terms of use" to "Điều khoản sử dụng",
        "privacy policy" to "Chính sách quyền riêng tư",
        "user agreement" to "Thỏa thuận người dùng",
        "accept all" to "Chấp nhận tất cả", "reject all" to "Từ chối tất cả",
        "cookie" to "Cookie", "cookies" to "Cookie", "manage cookies" to "Quản lý cookie",
        "wait" to "Chờ", "hold on" to "Chờ chút", "almost done" to "Gần xong rồi",
        "well done" to "Làm tốt lắm", "good job" to "Làm tốt lắm",
        "great" to "Rất tốt", "awesome" to "Tuyệt vời", "amazing" to "Tuyệt vời",
        "congrats" to "Chúc mừng", "nice" to "Tuyệt",
        "share to" to "Chia sẻ tới"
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
        "apple", "iphone", "ipad", "x",
        "vlog", "podcast", "blog", "livestream", "trailer", "premium", "pro",
        "zalo", "momo", "shopee", "tiki", "lazada", "grab"
    )

    private val MAX_LEN = 64

    // Dau cau cuoi: ... / … / 1 ky tu ! ? : ; , . + dau cau Trung (。！？；：，)
    private val TRAILING_PUNCT = Regex("(…|\\.{3}|[!?:;,.。！？；：，])$")

    // Dau cau Trung ban goc -> dau cau Latin chuan cho ban dich Viet
    private val CJK_PUNCT_MAP = mapOf(
        "。" to ".", "，" to ",", "？" to "?", "！" to "!",
        "；" to ";", "：" to ":", "、" to ","
    )
    // Nháy boc dau-cuoi doan van ban
    private val QUOTE_CHARS = "\"'“”‘’«»"
    // Trat tuon cua ban dich ML Kit
    private val SPACE_BEFORE_PUNCT = Regex("\\s+([,.!?;:…])")
    private val MULTI_SPACE = Regex("[\u00A0\u2007\u202F \t]{2,}")
    private val SPACE_IN_PARENS_OPEN = Regex("\\(\\s+")
    private val SPACE_IN_PARENS_CLOSE = Regex("\\s+\\)")

    // Thuat ngu dich sai pho bien: tu khoa ban goc -> (loi dich, ket qua chuan)
    // v1.7.0 — sua loi D9: tu khoa la regex \b…\b thay cho chuoi con — truoc
    // day "Research tools" (chua "search") cung kich hoat quy tac "search"
    // lam dich sai "tra cứu" thanh "tìm kiếm". v1.7.0 — D10: tu khoa chi ap
    // dung khi nguon la tieng Anh (polish dua theo englishSource).
    private val PAIR_FIXES = listOf(
        Triple(Regex("(?i)\\bsettings?\\b"), Regex("(?i)\\bthiết (?:lập|đặt)\\b"), "cài đặt"),
        Triple(Regex("(?i)\\bstorage\\b"), Regex("(?i)\\bkho lưu trữ\\b"), "bộ nhớ"),
        Triple(Regex("(?i)\\bnetworks?\\b"), Regex("(?i)\\bmạng lưới\\b"), "mạng"),
        Triple(Regex("(?i)\\bsearch(?:es|ing)?\\b"), Regex("(?i)\\btra cứu\\b"), "tìm kiếm"),
        Triple(Regex("(?i)\\bprivacy\\b"), Regex("(?i)\\bsự riêng tư\\b"), "quyền riêng tư"),
        Triple(Regex("(?i)\\bprofile\\b"), Regex("(?i)\\bhồ sơ(?: cá nhân)?\\b"), "trang cá nhân"),
        Triple(Regex("(?i)\\bdownload\\b"), Regex("(?i)\\btải về\\b"), "tải xuống"),
        Triple(Regex("(?i)\\bpassword\\b"), Regex("(?i)\\bmật mã\\b"), "mật khẩu"),
        Triple(Regex("(?i)\\bemail\\b"), Regex("(?i)\\bthư điện tử\\b"), "email"),
        Triple(Regex("(?i)\\bupdate\\b"), Regex("(?i)\\bnâng cấp\\b"), "cập nhật"),
        Triple(Regex("(?i)\\binternet\\b"), Regex("(?i)\\bmạng internet\\b"), "Internet"),
        Triple(Regex("(?i)\\bdelete\\b"), Regex("(?i)\\bloại bỏ\\b"), "xóa")
    )

    // ------------------------------------------------------------------
    // TU DIEN TRUNG -> VIET (key = chu Gian the; chu Phan the da duoc chuyen
    // ve Gian the truoc khi tra tu dien). Cac nhan UI Trung pho bien nhat —
    // ket qua chuan nhu nguoi ban giao, khong phu thuoc ML Kit.
    // ------------------------------------------------------------------
    private val ZH_TERMS: Map<String, String> = mapOf(
        // ----- Nut hanh dong -----
        "设置" to "Cài đặt", "取消" to "Hủy", "确定" to "Xác nhận",
        "确认" to "Xác nhận", "完成" to "Hoàn tất", "继续" to "Tiếp tục",
        "暂停" to "Tạm dừng", "下一步" to "Tiếp theo", "上一步" to "Quay lại",
        "返回" to "Quay lại", "跳过" to "Bỏ qua", "关闭" to "Đóng",
        "打开" to "Mở", "开启" to "Bật", "重试" to "Thử lại",
        "刷新" to "Làm mới", "开始" to "Bắt đầu", "停止" to "Dừng",
        "结束" to "Kết thúc", "保存" to "Lưu", "另存为" to "Lưu thành",
        "复制" to "Sao chép", "粘贴" to "Dán", "剪切" to "Cắt",
        "撤销" to "Hoàn tác", "重做" to "Làm lại", "全选" to "Chọn tất cả",
        "选择" to "Chọn", "取消选择" to "Bỏ chọn", "选择全部" to "Chọn tất cả",
        "清除" to "Xóa", "清空" to "Xóa hết", "删除" to "Xóa",
        "编辑" to "Chỉnh sửa", "新建" to "Tạo mới", "添加" to "Thêm",
        "发送" to "Gửi", "提交" to "Gửi", "分享" to "Chia sẻ",
        "收藏" to "Yêu thích", "点赞" to "Thích", "更多" to "Xem thêm",
        "展开" to "Mở rộng", "收起" to "Thu gọn", "查看" to "Xem",
        "查看详情" to "Xem chi tiết", "查看更多" to "Xem thêm",
        "查看全部" to "Xem tất cả", "详情" to "Chi tiết", "隐藏" to "Ẩn",
        "显示" to "Hiện", "锁定" to "Khóa", "解锁" to "Mở khóa",
        "允许" to "Cho phép", "禁止" to "Cấm", "同意" to "Đồng ý",
        "拒绝" to "Từ chối", "暂不" to "Để sau", "稍后再说" to "Để sau",
        "知道了" to "Đã biết", "我知道了" to "Tôi đã biết",
        "去设置" to "Mở Cài đặt", "去开启" to "Bật ngay",
        "不再提示" to "Không nhắc lại", "默认" to "Mặc định",
        "自定义" to "Tùy chỉnh", "排序" to "Sắp xếp", "筛选" to "Lọc",
        "过滤" to "Lọc", "标签" to "Nhãn", "分类" to "Danh mục",

        // ----- Tai khoan / dang nhap -----
        "登录" to "Đăng nhập", "登陆" to "Đăng nhập", "注册" to "Đăng ký",
        "退出" to "Thoát", "退出登录" to "Đăng xuất", "注销" to "Đăng xuất",
        "忘记密码" to "Quên mật khẩu", "找回密码" to "Quên mật khẩu",
        "修改密码" to "Đổi mật khẩu", "密码" to "Mật khẩu",
        "账号" to "Tài khoản", "帐号" to "Tài khoản",
        "用户名" to "Tên người dùng", "昵称" to "Biệt danh",
        "头像" to "Ảnh đại diện", "验证码" to "Mã xác minh",
        "手机号" to "Số điện thoại", "手机" to "Điện thoại",
        "邮箱" to "Email", "个人资料" to "Thông tin cá nhân",
        "个人中心" to "Trung tâm cá nhân", "我的" to "Của tôi",
        "主页" to "Trang chủ", "首页" to "Trang chủ",
        "游客" to "Khách", "电脑" to "Máy tính",

        // ----- Dieu huong / thong dung -----
        "消息" to "Tin nhắn", "通知" to "Thông báo", "搜索" to "Tìm kiếm",
        "搜索历史" to "Lịch sử tìm kiếm", "历史" to "Lịch sử",
        "浏览记录" to "Lịch sử duyệt", "帮助" to "Trợ giúp",
        "帮助中心" to "Trung tâm trợ giúp", "关于" to "Giới thiệu",
        "关于我们" to "Về chúng tôi", "联系我们" to "Liên hệ chúng tôi",
        "反馈" to "Phản hồi", "意见反馈" to "Phản hồi",
        "评价" to "Đánh giá", "评论" to "Bình luận", "评分" to "Đánh giá",
        "关注" to "Theo dõi", "粉丝" to "Người theo dõi",
        "私信" to "Tin nhắn riêng", "客服" to "Chăm sóc khách hàng",
        "客服中心" to "Trung tâm hỗ trợ", "公告" to "Thông báo",

        // ----- Media / thiet bi -----
        "拍照" to "Chụp ảnh", "相册" to "Thư viện ảnh",
        "相机" to "Máy ảnh", "图片" to "Hình ảnh", "视频" to "Video",
        "音乐" to "Nhạc", "音频" to "Âm thanh", "文件" to "Tệp",
        "文档" to "Tài liệu", "文件夹" to "Thư mục", "下载" to "Tải xuống",
        "上传" to "Tải lên", "安装" to "Cài đặt", "卸载" to "Gỡ cài đặt",
        "更新" to "Cập nhật", "升级" to "Nâng cấp",
        "检查更新" to "Kiểm tra cập nhật", "版本" to "Phiên bản",
        "新版本" to "Phiên bản mới", "发现新版本" to "Đã có phiên bản mới",
        "播放" to "Phát", "直播" to "Trực tiếp",

        // ----- Cai dat -----
        "语言" to "Ngôn ngữ", "语言设置" to "Cài đặt ngôn ngữ",
        "主题" to "Chủ đề", "字体" to "Phông chữ",
        "字体大小" to "Cỡ chữ", "字号" to "Cỡ chữ",
        "夜间模式" to "Chế độ tối", "深色模式" to "Chế độ tối",
        "浅色模式" to "Chế độ sáng", "振动" to "Rung",
        "声音" to "Âm thanh", "音量" to "Âm lượng", "亮度" to "Độ sáng",
        "清除缓存" to "Xóa bộ nhớ đệm", "清理缓存" to "Xóa bộ nhớ đệm",
        "存储" to "Bộ nhớ", "网络" to "Mạng", "流量" to "Dữ liệu di động",
        "蓝牙" to "Bluetooth", "权限" to "Quyền", "授权" to "Cấp quyền",
        "相机权限" to "Quyền máy ảnh", "通知权限" to "Quyền thông báo",
        "通知设置" to "Cài đặt thông báo", "账号设置" to "Cài đặt tài khoản",
        "通用" to "Chung", "模式" to "Chế độ", "快捷方式" to "Lối tắt",
        "自动播放" to "Tự động phát", "省流量模式" to "Chế độ tiết kiệm dữ liệu",

        // ----- Du lieu / sao luu -----
        "同步" to "Đồng bộ", "备份" to "Sao lưu", "恢复" to "Khôi phục",
        "加密" to "Mã hóa", "压缩" to "Nén", "解压" to "Giải nén",
        "导入" to "Nhập", "导出" to "Xuất", "电池" to "Pin", "电量" to "Pin",

        // ----- Thanh toan / kinh doanh -----
        "支付" to "Thanh toán", "付款" to "Thanh toán",
        "收款" to "Nhận tiền", "余额" to "Số dư", "充值" to "Nạp tiền",
        "提现" to "Rút tiền", "优惠券" to "Phiếu giảm giá",
        "会员" to "Thành viên", "签到" to "Điểm danh",
        "任务" to "Nhiệm vụ", "奖励" to "Phần thưởng", "邀请" to "Mời",
        "邀请码" to "Mã mời", "订单" to "Đơn hàng", "购买" to "Mua",
        "立即购买" to "Mua ngay", "购物" to "Mua sắm",
        "商城" to "Cửa hàng", "商店" to "Cửa hàng", "免费" to "Miễn phí",
        "免费试用" to "Dùng thử miễn phí", "价格" to "Giá",
        "折扣" to "Giảm giá", "数量" to "Số lượng", "金额" to "Số tiền",
        "合计" to "Tổng cộng", "地址" to "Địa chỉ", "城市" to "Thành phố",

        // ----- Trang thai -----
        "成功" to "Thành công", "失败" to "Thất bại", "等待" to "Đang chờ",
        "网络错误" to "Lỗi mạng", "网络异常" to "Lỗi mạng",
        "无网络" to "Không có mạng", "无数据" to "Chưa có dữ liệu",
        "暂无内容" to "Chưa có nội dung", "暂无数据" to "Chưa có dữ liệu",
        "未知" to "Không xác định", "加载失败" to "Không tải được",
        "加载中" to "Đang tải", "正在加载" to "Đang tải",
        "请稍候" to "Vui lòng đợi", "请稍等" to "Vui lòng đợi",
        "已完成" to "Đã hoàn thành", "未完成" to "Chưa hoàn thành",
        "进行中" to "Đang thực hiện", "剩余" to "Còn lại",
        "全部" to "Tất cả", "其他" to "Khác", "内容" to "Nội dung",
        "复制成功" to "Đã sao chép", "保存成功" to "Đã lưu",
        "发送成功" to "Đã gửi", "删除成功" to "Đã xóa",
        "操作成功" to "Thao tác thành công", "提交成功" to "Đã gửi thành công",

        // ----- QR / lien ket -----
        "二维码" to "Mã QR", "扫码" to "Quét mã",
        "扫描二维码" to "Quét mã QR", "复制链接" to "Sao chép liên kết",
        "打开链接" to "Mở liên kết", "用浏览器打开" to "Mở bằng trình duyệt",

        // ----- Lua chon nhanh -----
        "立即下载" to "Tải xuống ngay", "立即体验" to "Trải nghiệm ngay",
        "立即注册" to "Đăng ký ngay", "立即登录" to "Đăng nhập ngay",
        "立即开始" to "Bắt đầu ngay", "提示" to "Lưu ý", "注意" to "Lưu ý",
        "警告" to "Cảnh báo", "欢迎" to "Chào mừng", "恭喜" to "Chúc mừng",
        "对不起" to "Xin lỗi", "抱歉" to "Xin lỗi", "谢谢" to "Cảm ơn",
        "感谢" to "Cảm ơn", "你好" to "Xin chào", "是" to "Có",
        "否" to "Không", "男" to "Nam", "女" to "Nữ",
        "应用" to "Ứng dụng", "官方网站" to "Trang web chính thức",
        "隐私政策" to "Chính sách quyền riêng tư",
        "用户协议" to "Điều khoản người dùng",
        "服务条款" to "Điều khoản dịch vụ",
        "免责声明" to "Miễn trừ trách nhiệm", "协议" to "Thỏa thuận",
        "政策" to "Chính sách", "使用说明" to "Hướng dẫn sử dụng",
        "教程" to "Hướng dẫn", "示例" to "Ví dụ", "推荐" to "Đề xuất",
        "热门" to "Thịnh hành", "排行榜" to "Bảng xếp hạng",
        "活动" to "Sự kiện", "我的收藏" to "Yêu thích của tôi",
        "时间" to "Thời gian", "日期" to "Ngày"
    )

    /**
     * Tra ket qua chuan neu [core] la 1 nhan UI co trong tu dien (da xu ly
     * dau cau cuoi + kieu viet hoa). Tra ve null neu khong co trong tu dien.
     *
     * v1.7.0 — sua loi D10: tu dien phan theo NGON NGU NGUON. Truoc day key
     * tieng Anh (Gift, Tip, Note...) ap dung cho moi nguon — trong tieng Duc
     * "Gift" la chat doc, dich nham "Quà tặng". Nay:
     *  - "en"  -> chi TERMS (key tieng Anh)
     *  - "zh"  -> chi ZH_TERMS (key Trung, sau khi Phan the -> Gian the)
     *  - null  -> ca hai (tuong thich nguoi goi cu)
     *  - khac  -> khong tra gi (de bo dich xu ly theo ngon ngu do)
     */
    fun lookup(core: String, sourceLang: String? = null): String? {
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

        val key = stem.lowercase().replace('\u2019', '\'')
        val value = when (sourceLang) {
            "en" -> TERMS[key]
            "zh" -> ZH_TERMS[stem]
            null -> TERMS[key] ?: ZH_TERMS[stem]
            else -> null
        } ?: return null
        return applyCase(inner, value + punct)
    }

    /**
     * Lam mem ket qua dich ML Kit: chuan hoa dau cau, khoang trang, thuat
     * ngu va kieu viet hoa theo ban goc.
     *
     * v1.7.0: [englishSource] — nhom quy tac PAIR_FIXES dua tren tu khoa
     * tieng Anh chi ap dung khi nguon la tieng Anh (D10); tu khoa la regex
     * \b…\b thay cho chuoi con (D9).
     */
    fun polish(source: String, translated: String, englishSource: Boolean = true): String {
        var out = translated.trim()
        if (out.isEmpty() || out == "null") return translated

        // 1. Sua thuat ngu pho bien dua vao tu khoa trong ban goc
        if (englishSource) {
            for ((kw, wrong, fixed) in PAIR_FIXES) {
                if (kw.containsMatchIn(source)) out = wrong.replace(out) { mm -> preserveCase(mm.value, fixed) }
            }
        }

        // 2. Chuan chinh ta Viet: "xoá" -> "xóa", "wifi" -> "Wi-Fi"
        out = out.replace("XOÁ", "XÓA").replace("Xoá", "Xóa").replace("xoá", "xóa")
        out = out.replace(Regex("(?i)\\bwifi\\b"), "Wi-Fi")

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

    /** Doan goc ket bang dau nao thi ket qua ket bang dau do (…, ..., !, ?...).
     *  Dau cau Trung (。！？...) duoc doi sang dau Latin chuan cho tieng Viet. */
    private fun mirrorTrailingPunct(source: String, out: String): String {
        val s = TRAILING_PUNCT.find(source)?.value ?: return out
        val o = TRAILING_PUNCT.find(out)?.value
        if (s == o) return out
        val body = if (o != null) out.substring(0, out.length - o.length).trimEnd() else out
        return body + (CJK_PUNCT_MAP[s] ?: s)
    }

    /** Soi cheo kieu viet hoa cua ban goc sang ket qua.
     *  v1.4.0: chu khong phan biet hoa/thuong (Han/Nhat/Thai/Arabic...) thi
     *  giu nguyen ket qua — truoc day chu Han bi coi nhu "IN HOA" lam toan
     *  bo ban dich Viet bi viet HOA ca ("Cài đặt" -> "CÀI ĐẶT"). */
    private fun applyCase(source: String, out: String): String {
        val letters = source.count { it.isLetter() }
        if (letters == 0) return out
        val hasCase = source.any { it.isUpperCase() || it.isLowerCase() }
        if (!hasCase) return out
        // Ban goc IN HOA -> ket qua IN HOA (tieu de muc trong app)
        if (letters >= 2 && source == source.uppercase()) return out.uppercase()
        // Ban goc viet thuong -> viet thuong tu dau (tranh ten rieng / viet tat)
        // v1.7.0 — sua loi D8: khong viet thuong tu dau khi tu dau cua BAN GOC
        // la dang camelCase (iPhone, eBay, macOS...) — truoc day "iPhone
        // settings" ra "cài đặt iPhone" voi "c" thuong.
        val trimmed = source.trimStart()
        val first = trimmed.firstOrNull() ?: return out
        if (!first.isLowerCase()) return out
        val firstWord = trimmed.takeWhile { !it.isWhitespace() }
        if (firstWord.drop(1).any { it.isUpperCase() }) return out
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
        return out
    }

    /**
     * Kiem tra 1 tu (dang viet thuong) co phai ten rieng / viet tat khong duoc
     * viet thuong ky tu dau (dung boi VietnamesePolisher khi viet hoa dau cau).
     */
    fun isProperNoun(wordLower: String): Boolean = wordLower.lowercase() in PROPER_NOUNS

    /** Soi cheo kieu viet hoa — cho Phrasebook dung chung. */
    fun applyCasePublic(source: String, out: String): String = applyCase(source, out)

    private fun preserveCase(matched: String, replacement: String): String {
        val firstLetter = matched.firstOrNull { it.isLetter() }
        return if (firstLetter != null && firstLetter.isUpperCase()) {
            replacement.replaceFirstChar { it.uppercaseChar() }
        } else {
            replacement
        }
    }
}
