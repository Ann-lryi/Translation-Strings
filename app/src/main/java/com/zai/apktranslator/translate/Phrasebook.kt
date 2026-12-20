package com.zai.apktranslator.translate

/**
 * Sach cu phan (Phrasebook) — tap hop CAU nguyen khu thuong gap nhat trong
 * ung dung Android (loi nhac dang nhap, loi ket noi, loi tai len/tai xuong,
 * xac nhan hanh dong...).
 *
 * Khac voi UiGlossary (nhan ngan <= 64 ky tu), Phrasebook dam nhan cau dai
 * hon (<= 160 ky tu) va van giu nguyen tuyen doi 1:1 — chi khop khi CAU DU
 * (sau khi bo nhay boc + dau cau cuoi) nen khong bao gio lam lech cau dai
 * khong co trong sach cu. Ket qua la cau Viet "nguoi ban giao" cho ca nhung
 * cau ma ML Kit thuong dich "may moc".
 */
object Phrasebook {

    private const val MAX_LEN = 160

    private val PHRASES: Map<String, String> = mapOf(
        // ----- Dang nhap / tai khoan -----
        "please log in to continue" to "Vui lòng đăng nhập để tiếp tục",
        "please sign in to continue" to "Vui lòng đăng nhập để tiếp tục",
        "please log in first" to "Vui lòng đăng nhập trước",
        "you need to log in first" to "Bạn cần đăng nhập trước",
        "you are not logged in" to "Bạn chưa đăng nhập",
        "please enter your username" to "Vui lòng nhập tên người dùng của bạn",
        "please enter your password" to "Vui lòng nhập mật khẩu của bạn",
        "please enter your email address" to "Vui lòng nhập địa chỉ email của bạn",
        "please enter a valid email address" to "Vui lòng nhập địa chỉ email hợp lệ",
        "please enter a valid phone number" to "Vui lòng nhập số điện thoại hợp lệ",
        "please enter the verification code" to "Vui lòng nhập mã xác minh",
        "please enter the code we sent to your phone" to "Vui lòng nhập mã chúng tôi đã gửi tới điện thoại của bạn",
        "we have sent a verification code to your phone" to "Chúng tôi đã gửi mã xác minh tới điện thoại của bạn",
        "your password has been changed" to "Mật khẩu của bạn đã được thay đổi",
        "your account has been created" to "Tài khoản của bạn đã được tạo",
        "your account has been deleted" to "Tài khoản của bạn đã bị xóa",
        "your session has expired please log in again" to "Phiên đã hết hạn, vui lòng đăng nhập lại",
        "please verify your email address" to "Vui lòng xác minh địa chỉ email của bạn",
        "please verify your phone number" to "Vui lòng xác minh số điện thoại của bạn",
        "do you want to log out" to "Bạn có muốn đăng xuất không",

        // ----- Ket noi / loi mang -----
        "please check your internet connection and try again" to "Vui lòng kiểm tra kết nối Internet và thử lại",
        "please check your network connection and try again" to "Vui lòng kiểm tra kết nối mạng và thử lại",
        "please check your connection and try again" to "Vui lòng kiểm tra kết nối và thử lại",
        "unable to connect to the server" to "Không thể kết nối tới máy chủ",
        "unable to connect to server" to "Không thể kết nối tới máy chủ",
        "cannot connect to the server" to "Không thể kết nối tới máy chủ",
        "failed to connect to the server" to "Không thể kết nối tới máy chủ",
        "failed to load data please try again" to "Không thể tải dữ liệu, vui lòng thử lại",
        "failed to load please try again" to "Không thể tải, vui lòng thử lại",
        "something went wrong please try again" to "Đã xảy ra lỗi, vui lòng thử lại",
        "something went wrong please try again later" to "Đã xảy ra lỗi, vui lòng thử lại sau",
        "an error occurred please try again" to "Đã xảy ra lỗi, vui lòng thử lại",
        "an error occurred while loading data" to "Đã xảy ra lỗi khi tải dữ liệu",
        "you are currently offline" to "Bạn hiện đang ngoại tuyến",
        "please connect to the internet" to "Vui lòng kết nối Internet",
        "please connect to a network" to "Vui lòng kết nối mạng",
        "network request failed" to "Yêu cầu mạng thất bại",
        "the server is busy please try again later" to "Máy chủ đang bận, vui lòng thử lại sau",
        "request timed out please try again" to "Yêu cầu hết thời gian chờ, vui lòng thử lại",
        "connection error please try again" to "Lỗi kết nối, vui lòng thử lại",

        // ----- Tai len / tai xuong -----
        "upload failed please try again" to "Tải lên thất bại, vui lòng thử lại",
        "download failed please try again" to "Tải xuống thất bại, vui lòng thử lại",
        "the file is too large" to "Tệp quá lớn",
        "the file size exceeds the limit" to "Kích thước tệp vượt quá giới hạn",
        "unsupported file format" to "Định dạng tệp không được hỗ trợ",
        "this file format is not supported" to "Định dạng tệp này không được hỗ trợ",
        "file downloaded successfully" to "Đã tải tệp thành công",
        "uploading please wait" to "Đang tải lên, vui lòng đợi",
        "downloading please wait" to "Đang tải xuống, vui lòng đợi",
        "your video is being uploaded" to "Video của bạn đang được tải lên",
        "your video has been uploaded" to "Video của bạn đã được tải lên",
        "photo uploaded successfully" to "Đã tải ảnh lên thành công",

        // ----- Xac nhan hanh dong -----
        "are you sure you want to do this" to "Bạn có chắc chắn muốn làm điều này không",
        "are you sure you want to leave" to "Bạn có chắc chắn muốn rời đi không",
        "are you sure you want to delete this photo" to "Bạn có chắc chắn muốn xóa ảnh này không",
        "are you sure you want to delete this video" to "Bạn có chắc chắn muốn xóa video này không",
        "are you sure you want to delete this file" to "Bạn có chắc chắn muốn xóa tệp này không",
        "are you sure you want to delete your account" to "Bạn có chắc chắn muốn xóa tài khoản không",
        "are you sure you want to remove this item" to "Bạn có chắc chắn muốn gỡ bỏ mục này không",
        "are you sure you want to discard your changes" to "Bạn có chắc chắn muốn loại bỏ thay đổi không",
        "are you sure you want to clear all data" to "Bạn có chắc chắn muốn xóa tất cả dữ liệu không",
        "this will permanently delete your data" to "Thao tác này sẽ xóa vĩnh viễn dữ liệu của bạn",
        "all your data will be lost" to "Toàn bộ dữ liệu của bạn sẽ bị mất",
        "once deleted it cannot be recovered" to "Sau khi xóa sẽ không thể khôi phục",

        // ----- Quyen -----
        "we need access to your photos" to "Chúng tôi cần quyền truy cập ảnh của bạn",
        "we need access to your camera" to "Chúng tôi cần quyền truy cập máy ảnh của bạn",
        "we need access to your location" to "Chúng tôi cần quyền truy cập vị trí của bạn",
        "we need access to your contacts" to "Chúng tôi cần quyền truy cập danh bạ của bạn",
        "we need access to your storage" to "Chúng tôi cần quyền truy cập bộ nhớ của bạn",
        "this app needs camera permission to take photos" to "Ứng dụng cần quyền máy ảnh để chụp ảnh",
        "this app needs storage permission to save files" to "Ứng dụng cần quyền bộ nhớ để lưu tệp",
        "please grant the permission in settings" to "Vui lòng cấp quyền trong phần Cài đặt",
        "permission required to continue" to "Cần cấp quyền để tiếp tục",

        // ----- Dong bo / cap nhat -----
        "syncing your data please wait" to "Đang đồng bộ dữ liệu, vui lòng đợi",
        "your data has been synced" to "Dữ liệu của bạn đã được đồng bộ",
        "no new version found" to "Không có phiên bản mới",
        "you are using the latest version" to "Bạn đang dùng phiên bản mới nhất",
        "a new version is available please update" to "Có phiên bản mới, vui lòng cập nhật",
        "update completed" to "Đã cập nhật xong",

        // ----- Noi dung -----
        "no content yet" to "Chưa có nội dung",
        "nothing here yet" to "Chưa có gì ở đây",
        "there is nothing here" to "Không có gì ở đây",
        "no comments yet" to "Chưa có bình luận nào",
        "be the first to comment" to "Hãy là người đầu tiên bình luận",
        "no notifications yet" to "Chưa có thông báo nào",
        "no messages yet" to "Chưa có tin nhắn nào",
        "start chatting with your friends" to "Bắt đầu trò chuyện với bạn bè của bạn",
        "content is not available in your region" to "Nội dung không khả dụng tại khu vực của bạn",
        "this content is not available" to "Nội dung này không khả dụng",
        "this video is not available" to "Video này không khả dụng",
        "the page you are looking for does not exist" to "Trang bạn tìm kiếm không tồn tại",
        "you have reached the end" to "Bạn đã xem hết rồi",

        // ----- Khac -----
        "please wait while we process your request" to "Vui lòng đợi trong khi chúng tôi xử lý yêu cầu của bạn",
        "processing please wait" to "Đang xử lý, vui lòng đợi",
        "thanks for your feedback" to "Cảm ơn phản hồi của bạn",
        "thank you for your feedback" to "Cảm ơn phản hồi của bạn",
        "your feedback has been submitted" to "Phản hồi của bạn đã được gửi",
        "your report has been submitted" to "Báo cáo của bạn đã được gửi",
        "we appreciate your patience" to "Cảm ơn sự kiên nhẫn của bạn",
        "share your thoughts" to "Chia sẻ suy nghĩ của bạn",
        "tell us what you think" to "Hãy cho chúng tôi biết bạn nghĩ sao",
        "invite your friends to join" to "Mời bạn bè của bạn tham gia",
        "daily check in for rewards" to "Điểm danh hằng ngày để nhận thưởng",
        "come back tomorrow for more rewards" to "Quay lại ngày mai để nhận thêm phần thưởng",
        "you have earned a new badge" to "Bạn vừa nhận được một huy hiệu mới",
        "congratulations you have completed all tasks" to "Chúc mừng bạn đã hoàn thành tất cả nhiệm vụ",

        // ----------------------------------------------------------------
        // v1.4.0: SACH CU TIENG TRUNG (chu Gian the — Phan the da duoc chuyen
        // ve Gian the truoc khi tra). Cac cau thong bao pho bien nhat trong
        // app Trung, tra chuan ngay lap tuc khong qua ML Kit.
        // ----------------------------------------------------------------
        "请输入密码" to "Vui lòng nhập mật khẩu",
        "请输入用户名" to "Vui lòng nhập tên người dùng",
        "请输入手机号" to "Vui lòng nhập số điện thoại",
        "请输入验证码" to "Vui lòng nhập mã xác minh",
        "网络连接失败" to "Không thể kết nối mạng",
        "网络连接错误" to "Lỗi kết nối mạng",
        "网络错误请重试" to "Lỗi mạng, vui lòng thử lại",
        "加载中请稍候" to "Đang tải, vui lòng đợi",
        "正在加载请稍候" to "Đang tải, vui lòng đợi",
        "操作失败请重试" to "Thao tác thất bại, vui lòng thử lại",
        "操作成功" to "Thao tác thành công",
        "确定要删除吗" to "Bạn có chắc chắn muốn xóa không",
        "是否确定删除" to "Bạn có chắc chắn muốn xóa không",
        "删除后不可恢复" to "Sau khi xóa sẽ không thể khôi phục",
        "是否退出应用" to "Bạn có muốn thoát ứng dụng không",
        "是否清除缓存" to "Bạn có muốn xóa bộ nhớ đệm không",
        "暂无更多内容" to "Không còn nội dung nào nữa",
        "下拉刷新更多" to "Kéo xuống để làm mới",
        "检查更新失败" to "Không thể kiểm tra cập nhật",
        "已是最新版本" to "Bạn đang dùng phiên bản mới nhất",
        "发现新版本" to "Đã có phiên bản mới",
        "是否允许访问相册" to "Cho phép truy cập thư viện ảnh",
        "是否允许访问相机" to "Cho phép truy cập máy ảnh",
        "是否允许访问位置" to "Cho phép truy cập vị trí",
        "请开启通知权限" to "Vui lòng bật quyền thông báo",
        "登录成功" to "Đăng nhập thành công",
        "注册成功" to "Đăng ký thành công",
        "修改成功" to "Đã thay đổi thành công",
        "下载完成" to "Tải xuống hoàn tất",
        "安装成功" to "Đã cài đặt thành công",
        "账号或密码错误" to "Tài khoản hoặc mật khẩu không đúng",
        "密码错误" to "Mật khẩu không đúng",
        "验证码错误" to "Mã xác minh không đúng",
        "验证码已过期" to "Mã xác minh đã hết hạn",
        "服务器错误请稍后再试" to "Lỗi máy chủ, vui lòng thử lại sau",
        "请求超时请重试" to "Hết thời gian chờ, vui lòng thử lại"
    )

    // Dau cau cuoi giong UiGlossary (kem dau cau Trung)
    private val TRAILING_PUNCT = Regex("(…|\\.{3}|[!?:;,.。！？；：，])$")

    /**
     * Tra cau Viet chuan neu [core] khop nguyen cau trong sach cu,
     * da soi cheo dau cau cuoi + kieu viet hoa. Tra ve null neu khong khop.
     */
    fun lookup(core: String): String? {
        if (core.length > MAX_LEN) return null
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

        val value = PHRASES[stem.lowercase().replace('\u2019', '\'')] ?: return null
        return UiGlossary.applyCasePublic(inner, value + punct)
    }

    private const val QUOTE_CHARS = "\"'“”‘’«»"
}
