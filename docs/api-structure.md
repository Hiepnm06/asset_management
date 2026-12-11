# gw-asset-management — Cấu trúc API

Tài liệu này mô tả **khung (contract)** mà gateway đang cung cấp. Danh sách `cmd` thật và schema dữ liệu tương ứng nằm trong database PostgreSQL, cần được điền vào phần 5.

Gateway: Java 21, Jetty. Hai cổng cấu hình trong `config/app_config.cfg`:

| Cổng | Giao thức | Vai trò |
|---|---|---|
| `monitor.port` = 9001 | HTTP | Đọc dữ liệu qua stored procedure, giám sát |
| `socket.port` = 9000 | TCP | Hệ thống nguồn đẩy dữ liệu vào, ghi bất đồng bộ |

Chưa có xác thực hay phân quyền ở bất kỳ cổng nào. Cổng TCP chỉ lọc theo IP (`socket.ip.whitelist`).

---

## 1. HTTP `POST /backProcess`

Cổng vào duy nhất để gọi logic trong database. Mọi `cmd` đều được chuyển nguyên vào stored procedure; gateway không kiểm tra `cmd`.

### Request

- Method: `POST`
- Header: `Content-Type: application/json`
- Header tuỳ chọn: `X-Trace-Id: <chuỗi>`. Không gửi thì gateway tự sinh UUID.

```json
{
  "cmd": "<tên lệnh>",
  "data": { }
}
```

| Trường | Kiểu | Bắt buộc | Ghi chú |
|---|---|---|---|
| `cmd` | string | Có | Tên lệnh, truyền vào tham số 1 của procedure |
| `data` | JSON object | Có | Tham số của lệnh. Thiếu `data` thì gateway lỗi NPE và trả `iRc=500` |
| `group` | string | Không | Có trong DTO nhưng không dùng |

### Response

HTTP status khớp với `iRc` (`200` khi thành công, `400`/`500` khi lỗi); body luôn có cùng cấu trúc.

```json
{
  "iRc": 1,
  "sRs": "OK",
  "txId": "3f1c9a52-....",
  "data": [ { "<cột>": "<giá trị>" } ]
}
```

| Trường | Ý nghĩa |
|---|---|
| `iRc` | `1` = thành công. `400` = lỗi nghiệp vụ (`RAISE EXCEPTION` từ DB). `500` = lỗi hệ thống |
| `sRs` | `"OK"`, message của `RAISE EXCEPTION` (khi `iRc=400`) hoặc `"Lỗi hệ thống"` |
| `txId` | Trace id, dùng tìm log: `[traceId=<txId>]` trong `./logs/app.log` |
| `data` | Danh sách dòng kết quả (mỗi dòng là object `tên cột -> giá trị`); `null` khi lỗi. Cột kiểu `jsonb` được parse thành object/mảng thường |

### Lỗi

- `RAISE EXCEPTION` từ DB (SQLState `P0001`) ra `iRc=400`, HTTP `400`, `sRs` là message của exception.
- Mọi lỗi còn lại (JSON sai, thiếu `data`, lỗi SQL khác, mất kết nối) ra `iRc=500`, HTTP `500`, `sRs="Lỗi hệ thống"`. Nội dung lỗi thật chỉ có trong log server.
- Giao dịch được `rollback` khi procedure lỗi.

### Cách gateway gọi DB

```sql
CALL asset_management.sp_process_command(?, ?::jsonb, ?, ?)
--                               cmd   data    email  OUT refcursor
```

- Gateway gọi `asset_management.sp_process_command` trước. Nếu procedure trả SQLState `P0001` với thông báo `Lệnh không được hỗ trợ`, gateway gọi tiếp `approval.sp_process_command` với cùng tham số; các lỗi nghiệp vụ khác không kích hoạt fallback.
- Tham số 1: `cmd` (text).
- Tham số 2: `data` dạng chuỗi JSON, ép sang `jsonb`.
- Tham số 3: `email` (text), lấy từ claim `email` trong JWT ở header `Authorization: Bearer <token>`. Gateway không kiểm tra chữ ký hay hạn token. Không có token hoặc token sai định dạng thì truyền `NULL`.
- Tham số 4: OUT, một `refcursor`. Gateway đọc toàn bộ cursor thành `data[]`, rồi `commit`.
- Mỗi request dùng một connection riêng với `autoCommit=false`.

---

## 2. HTTP `GET /monitor`

Không tham số. Trả JSON số liệu runtime, ví dụ: `cpuLoad`, `heapUsedMB`, `heapMaxMB`, `activeConnections`, `totalConnectionsToday`, `dbQueueSize`, `dbQueueRemainingCapacity`, cùng một số trường khác.

`GET /` phục vụ trang `webapp/index.html`.

---

## 3. TCP (cổng 9000) — đẩy dữ liệu vào

### Khung gói tin

```
| length (2 byte, big-endian, unsigned) | payload (UTF-8, N byte) |
```

Tối đa 65.535 byte mỗi gói.

### Payload

```json
{ "cmd": "<tên lệnh>", "data": { } }
```

Server **không bao giờ trả ACK** cho dữ liệu. Chỉ có:
- Client gửi `PING` thì server trả `PONG` (cùng khung gói tin).
- Không có gói nào trong 60 giây thì server gửi `PING` tối đa 3 lần rồi ngắt kết nối.
- `{"cmd":"hb","data":{}}` được bỏ qua (heartbeat kiểu cũ).

### Lệnh đang hỗ trợ (mã hoá cứng trong `ProcessMessageWorker`)

Nhánh 1 — `cmd` nằm trong `postgre.cmds`. Bắt buộc `data.C_CARD_ID` (chuỗi, không rỗng). Upsert theo `external_id`, `source_system = 'FINRA'`.

| cmd | Bảng |
|---|---|
| `FINRA.CUSTOMER_INFO` | `analysis.customer_info` |
| `FINRA.ASSET_INFO` | `analysis.asset` |

Nhánh 2 — các `cmd` còn lại. Bắt buộc `data.RPT_DATE` (`dd/MM/yyyy`). Upsert theo `rpt_date` (kèm khoá phụ nếu có), toàn bộ `data` lưu vào cột `payload` (jsonb), cột `status` là `INSERTED`/`UPDATED`.

| cmd | Bảng `analysis.*` | Khoá phụ trong `data` |
|---|---|---|
| `FINRA.KPI_REPORT` | `summary_report` | — |
| `FINRA.BRANCH_REPORT` | `summary_report_branch` | `C_BRANCH_CODE` |
| `FINRA.PNL_SUMMARY_REPORT` | `summary_report_pnl` | — |
| `FINRA.INVEST_REPORT` | `summary_report_invest` | — |
| `FINRA.INVEST_APARTMENT_REPORT` | `summary_report_invest_apartment` | `APARTMENT_CODE` |
| `FINRA.INVEST_PARTNER_REPORT` | `summary_report_invest_partner` | `PARTNER_CODE` |
| `FINRA.PRODUCT_REPORT` | `summary_report_product` | `C_PRODUCT_CODE` |
| `FINRA.TERM_REPORT` | `summary_report_term` | `C_TERM` |
| `FINRA.FINRA_SHIELD_APARTMENT` | `summary_report_finra_shield` | `APARTMENT_CODE` |
| `FINRA.DEBT_GROUP_REPORT` | `summary_report_debt_group` | `DEBT_GROUP_CODE` |
| `FINRA.LIQUIDITY_REPORT` | `summary_report_liquidity` | — |

---

## 4. Quy ước chung

- Mọi giá trị trong `data` là JSON; tên khoá của TCP viết hoa kiểu cột nguồn (`RPT_DATE`, `C_CARD_ID`, ...).
- Ngày dùng định dạng `dd/MM/yyyy`; múi giờ JVM và DB là `Asia/Ho_Chi_Minh`.
- Lỗi và log: tìm theo `traceId`.

---

## 5. Việc cần làm: danh sách API thật theo database

Phần 1 chỉ cho biết khung gọi. Cần xác định **mọi `cmd` mà `asset_management.sp_process_command` hỗ trợ** bằng cách đọc database, rồi điền bảng dưới đây.

Gợi ý các bước:

1. Kết nối PostgreSQL theo `config/app_config.cfg` (`postgre.url`, user có quyền đọc catalog). Đừng ghi hay chạy thử `CALL` trên DB thật khi chưa được phép.
2. Lấy định nghĩa procedure: `SELECT pg_get_functiondef(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname = 'asset_management' AND p.proname = 'sp_process_command';`
3. Từ thân procedure, liệt kê mọi nhánh `cmd` (CASE/IF), tham số đọc từ `data` (khoá, kiểu, bắt buộc hay không), các bảng/view được đọc, và các cột trả về trong refcursor.
4. Ghi các `RAISE EXCEPTION` (mã lỗi và thông báo) để thiết kế mã lỗi trả cho client sau này.
5. Đối chiếu các bảng `analysis.*` ở mục 3 để mô tả schema (cột, kiểu, khoá `UNIQUE`/`ON CONFLICT`).

Bảng cần điền:

| cmd | Mô tả | `data` đầu vào (khoá, kiểu, bắt buộc) | Cột trả về (`data[]`) | Bảng/view dùng | Lỗi `RAISE` |
|---|---|---|---|---|---|
| | | | | | |

Mỗi dòng nên kèm ví dụ request và response mẫu.
