# AstraGuard 0.1.0

Plugin **phát hiện hack client / mod gian lận** cho Paper 1.21.x (Java 21). Mặc định **chỉ cảnh báo nhân viên**, không tự phạt.

## Kiểm tra gì
| Loại | Phát hiện |
|---|---|
| `client-brand` | Tên client nằm trong danh sách đen (wurst, meteor, liquidbounce...) |
| `client-channel` | Mod đăng ký kênh bị cấm (World Downloader `wdl:init`...) |
| `speed` | Tốc độ chạy ngang quá mức (có tính Speed, băng, walkSpeed) |
| `fly` | Lơ lửng giữa không trung, bay lên liên tục quá cao |
| `reach` | Đánh từ xa hơn tầm cho phép |
| `killaura` | Đánh lệch hướng nhìn, đánh nhiều mục tiêu cùng lúc |
| `autoclicker` | Bấm quá nhanh hoặc đều như máy |

Có miễn trừ để tránh báo oan: dịch chuyển, bị đánh văng, elytra, riptide, phương tiện, chế độ bay, nước, thang, mạng nhện, slime, thuyền, lag (ping/TPS), mới vào server.

## Lệnh (`/astraguard`, `/ag`)
- `/ag alerts` bật / tắt nhận cảnh báo
- `/ag clients` xem client (brand) của mọi người chơi online
- `/ag info <người chơi>` client, kênh mod, VL
- `/ag clear <người chơi>` xóa VL, `/ag reload` tải lại config

Quyền: `astraguard.admin` (op), `astraguard.alerts` (op), `astraguard.bypass` (không bị kiểm tra).

## Cách dùng khuyến nghị
1. Cài và để `punish.enabled: false` vài ngày. Xem cảnh báo trong game và `violations.log`.
2. Nếu thấy báo oan nhiều ở một loại, nâng ngưỡng của loại đó trong `config.yml` hoặc tắt (`enabled: false`).
3. Khi yên tâm, bật `punish.enabled: true` và chỉnh `punish-vl` + `commands` (ví dụ đổi `kick` thành lệnh tempban của bạn).

## Giới hạn (nói thật)
- Máy chủ **không thấy được mod trên máy người chơi**. Plugin chỉ dựa vào hành vi (di chuyển, đánh) và vài dấu hiệu client. Hack tinh vi, hack giả brand "vanilla" hoặc hack đánh chậm vẫn có thể lọt.
- Đây là bộ kiểm tra cơ bản. Server lớn nên dùng thêm một anti-cheat chuyên dụng (Grim, Vulcan...) cho các hack tinh vi như scaffold, velocity, phase, timer.
- Luôn thử trên server test với tài khoản thường, không dùng hack, để chắc không báo oan trước khi bật phạt.

## Build
Repo dạng flat (file .java ở thư mục gốc). Đẩy lên GitHub, tab **Actions** sẽ tự build ra `AstraGuard.jar`.
