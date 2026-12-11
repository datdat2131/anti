# AstraGuard 0.2.0

Plugin **phát hiện hack client / mod gian lận** cho Paper 1.21.x (Java 21). Mặc định **chỉ cảnh báo nhân viên**, không tự phạt.

## Kiểm tra gì
| Loại | Phát hiện |
|---|---|
| `mod-detected` | **Dò mod hack bằng khóa dịch**: Meteor Client, ThunderHack... Không bị giả brand đánh lừa |
| `client-brand` | Tên client nằm trong danh sách đen, hoặc không nằm trong danh sách trắng |
| `client-spoof` | Khai brand vanilla nhưng đăng ký kênh của mod |
| `client-channel` | Mod đăng ký kênh bị cấm (World Downloader `wdl:init`...) |
| `speed` | Tốc độ chạy ngang quá mức (có tính Speed, băng, walkSpeed) |
| `fly` | Lơ lửng giữa không trung, bay lên liên tục quá cao |
| `reach` | Đánh từ xa hơn tầm cho phép |
| `hitbox` | Đòn trúng dù tia nhìn lệch khỏi hộp va chạm thật (hack phóng to hitbox) |
| `killaura` | Đánh lệch hướng, nhiều mục tiêu cùng lúc, đánh xuyên block, giật đầu rồi trả về, tỉ lệ trúng tuyệt đối / không vung tay |
| `autoclicker` | Bấm quá nhanh hoặc đều như máy |

Có miễn trừ để tránh báo oan: dịch chuyển, bị đánh văng, elytra, riptide, phương tiện, chế độ bay, nước, thang, mạng nhện, slime, thuyền, lag (ping/TPS), mới vào server.

## Lệnh (`/astraguard`, `/ag`)
- `/ag alerts` bật / tắt nhận cảnh báo
- `/ag clients` xem client (brand) của mọi người chơi online
- `/ag info <người chơi>` client, kênh mod, mod hack đã dò thấy, VL
- `/ag scan <người chơi>` / `/ag scanall` dò mod bằng khóa dịch ngay
- `/ag clear <người chơi>` xóa VL, `/ag reload` tải lại config

Quyền: `astraguard.admin` (op), `astraguard.alerts` (op), `astraguard.bypass` (không bị kiểm tra).

## Cách dùng khuyến nghị
1. Cài và để `punish.enabled: false` vài ngày. Xem cảnh báo trong game và `violations.log`.
2. Nếu thấy báo oan nhiều ở một loại, nâng ngưỡng của loại đó trong `config.yml` hoặc tắt (`enabled: false`).
3. Khi yên tâm, bật `punish.enabled: true` và chỉnh `punish-vl` + `commands` (ví dụ đổi `kick` thành lệnh tempban của bạn).

## Dò mod bằng khóa dịch (cách hoạt động)
Meteor (`ServerSpoof`) và ThunderHack (`ClientSpoof`) đều có module giả brand, nên chỉ kiểm tra brand thì chúng lọt. Plugin dùng cách khác:
server mở một cái đe có tên vật phẩm là **khóa dịch** của mod (vd `key.meteor-client.open-gui`). Máy người chơi tự dịch khóa này bằng file ngôn ngữ của các mod đã cài rồi gửi chữ đã dịch về: mod có cài thì nhận lại chữ đã dịch, không cài thì nhận lại đúng khóa gốc.
Người chơi chỉ thấy cái đe nháy lên rất nhanh một lần khi vào server. Thêm mod khác bằng cách thêm "Tên|khóa dịch" vào `client.translation-check.keys` (tìm khóa trong file `assets/<modid>/lang/en_us.json` của mod).

## Giới hạn (nói thật)
- Máy chủ **không thấy được mod trên máy người chơi**. Plugin chỉ dựa vào hành vi (di chuyển, đánh) và vài dấu hiệu client. Hack tinh vi, hack giả brand "vanilla" hoặc hack đánh chậm vẫn có thể lọt.
- Đây là bộ kiểm tra cơ bản. Server lớn nên dùng thêm một anti-cheat chuyên dụng (Grim, Vulcan...) cho các hack tinh vi như scaffold, velocity, phase, timer.
- Luôn thử trên server test với tài khoản thường, không dùng hack, để chắc không báo oan trước khi bật phạt.

## Build
Repo dạng flat (file .java ở thư mục gốc). Đẩy lên GitHub, tab **Actions** sẽ tự build ra `AstraGuard.jar`.
