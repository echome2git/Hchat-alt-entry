# 票务抢单控制台。用当前登录 token 调云函数，不使用抓包签名。
# 运行：source ~/py313/bin/activate && python plugins/票务监控/grab.py

import hashlib
import hmac
import inspect
import json
import re
import ssl
import time
import uuid
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path

SPACE = "env-00jy6ghz9cbt"
APP_ID = "2021006167672446"
ACCESS = "LXWtx1MdsyBcirni"
SECRET = "3sih3FZn7c8oRGT9"
ENDPOINT = "https://env-00jy6ghz9cbt.api-hz.cloudbasefunction.cn/functions/invokeFunction"
ROUTER = "shopping-uni-cloud-router"
CLIENT_DB = "DCloud-clientDB"
UNI_ID = "uni-id-co"
HOST = "https://1278.liaowenhui.top"
TOKEN_FILE = Path(__file__).with_name(".ticket_token")
WXPUSHER_FILE = Path(__file__).with_name(".wxpusher")
WXPUSHER_URL = "https://wxpusher.zjiecode.com/api/send/message"
POLL_SEC = 5


def log(action, detail):
    frame = inspect.currentframe()
    line = frame.f_back.f_lineno if frame is not None and frame.f_back is not None else 0
    now = datetime.now().strftime("%m-%d %H:%M:%S")
    print(f"[{now}] [grab.py][{action}] line={line} {detail}", flush=True)


def compact(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":"))


def sha256_hex(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def sign(function_name, timestamp, body):
    keys = [
        "x-client-timestamp",
        "x-from-app-id",
        "x-from-env-id",
        "x-from-function-name",
        "x-from-instance-id",
        "x-to-env-id",
        "x-to-function-name",
    ]
    values = {
        "x-client-timestamp": timestamp,
        "x-from-app-id": APP_ID,
        "x-from-env-id": SPACE,
        "x-from-function-name": function_name,
        "x-from-instance-id": timestamp,
        "x-to-env-id": SPACE,
        "x-to-function-name": function_name,
    }
    block = "".join(key + ":" + values[key] + "\n" for key in keys)
    signed = ";".join(keys)
    canonical = "POST\n/functions/invokeFunction\n\n" + block + "\n" + signed + "\n" + sha256_hex(body) + "\n"
    to_sign = "HMAC-SHA256\n" + timestamp + "\n" + sha256_hex(canonical) + "\n"
    signature = hmac.new(SECRET.encode("utf-8"), to_sign.encode("utf-8"), hashlib.sha256).hexdigest()
    return "HMAC-SHA256 Credential=" + ACCESS + ", SignedHeaders=" + signed + ", Signature=" + signature, values


def client_info():
    return {
        "PLATFORM": "web",
        "OS": "android",
        "APPID": "__UNI__6D7061B",
        "uniPlatform": "web",
        "locale": "zh-Hans",
        "LOCALE": "zh-Hans",
    }


def post_once(function_name, body, action_name):
    timestamp = str(int(time.time() * 1000))
    rid = str(uuid.uuid4())
    authorization, signed_headers = sign(function_name, timestamp, body)
    headers = {
        "Content-Type": "application/json",
        "User-Agent": "Mozilla/5.0 MicroMessenger/8.0.78",
        "Origin": HOST,
        "Referer": HOST + "/",
        "x-request-id": rid,
        "x-trace-id": rid,
        "x-alipay-callid": rid,
        "x-alipay-source": "client",
        "Authorization": authorization,
    }
    headers.update(signed_headers)
    request = urllib.request.Request(ENDPOINT, data=body.encode("utf-8"), headers=headers, method="POST")
    try:
        with urllib.request.urlopen(request, timeout=20, context=ssl.create_default_context()) as response:
            text = response.read().decode("utf-8", "replace")
            http = response.status
    except urllib.error.HTTPError as err:
        text = err.read().decode("utf-8", "replace")
        http = err.code
    except (urllib.error.URLError, TimeoutError, ssl.SSLError, OSError) as err:
        log("call", "action=" + action_name + " 网络失败 err=" + str(err))
        raise RuntimeError("网络失败 " + str(err)) from err
    log("call", "action=" + action_name + " http=" + str(http) + " bodyLen=" + str(len(text)))
    if http >= 400:
        raise RuntimeError("http " + str(http) + " " + text[:180].replace("\n", " "))
    if text.strip() == "":
        return {}
    try:
        return json.loads(text)
    except json.JSONDecodeError as err:
        snippet = text[:180].replace("\n", " ")
        log("call", "action=" + action_name + " 响应不是 JSON err=" + str(err) + " body=" + snippet)
        raise RuntimeError("响应不是 JSON " + snippet) from err


def post(function_name, body_obj, action_name):
    body = compact(body_obj)
    last_err = None
    for attempt in (1, 2):
        try:
            return post_once(function_name, body, action_name)
        except RuntimeError as err:
            last_err = err
            if "网络失败" not in str(err) or attempt == 2:
                raise
            log("call", "action=" + action_name + " 第" + str(attempt) + "次失败，1 秒后重试 err=" + str(err))
            time.sleep(1)
    raise RuntimeError("网络失败 " + str(last_err))


def call(token, action, data):
    return post(ROUTER, {
        "action": action,
        "data": data,
        "clientInfo": client_info(),
        "uniIdToken": token,
    }, action)


def auth_failed(res):
    code = res.get("code")
    if code == 200:
        return False
    if code in (401, 30202, 30203):
        return True
    message = str(res.get("message", "")) + str(res.get("errMsg", ""))
    return "请登录" in message or "未登录" in message


def as_int(value):
    try:
        return int(value)
    except (TypeError, ValueError):
        return 0


def is_started(sku):
    start = sku.get("start")
    if isinstance(start, bool):
        return start
    return str(start).lower() in ("true", "1")


def text_of(value):
    if value is None:
        return ""
    return str(value).strip()


def project_id(item):
    raw = item.get("_id")
    if isinstance(raw, dict):
        value = text_of(raw.get("_value"))
        if value:
            return value
    children = project_children(item)
    if children:
        return text_of(children[0].get("ticket_id"))
    return ""


def project_children(item):
    raw = item.get("_id")
    if isinstance(raw, dict) and isinstance(raw.get("my-ticketChild"), list):
        return raw.get("my-ticketChild")
    return []


def sku_id(sku, index):
    value = text_of(sku.get("_id"))
    if value:
        return value
    return "idx" + str(index) + ":" + text_of(sku.get("title"))


def check_login(token):
    res = call(token, "user/login", {})
    if auth_failed(res) or res.get("code") != 200:
        message = text_of(res.get("message")) or "登录态无效"
        raise RuntimeError(message)
    data = res.get("data") if isinstance(res.get("data"), dict) else {}
    nick = text_of(data.get("nickName")) or text_of(data.get("name")) or "已登录"
    return nick


def fetch_projects(token):
    rows = []
    seen = set()
    skip = 0
    for _ in range(20):
        res = call(token, "ticket/getTickeList", {"skip": skip})
        if auth_failed(res):
            raise RuntimeError("登录已失效")
        if res.get("code") != 200:
            raise RuntimeError(text_of(res.get("message")) or "获取项目失败")
        batch = res.get("data") if isinstance(res.get("data"), list) else []
        if not batch:
            break
        fresh = 0
        for item in batch:
            pid = project_id(item)
            if pid and pid not in seen:
                seen.add(pid)
                rows.append(item)
                fresh += 1
        skip = len(rows)
        if fresh == 0:
            break
    log("projects", "count=" + str(len(rows)))
    return rows


def fetch_skus(token, ticket_id, child_id):
    res = call(token, "ticketChildList/getticketChildLists", {
        "ticket_id": ticket_id,
        "ticketChild_id": child_id,
    })
    if auth_failed(res):
        raise RuntimeError("登录已失效")
    if res.get("code") != 200:
        raise RuntimeError(text_of(res.get("message")) or "获取规格失败")
    data = res.get("data")
    return data if isinstance(data, list) else []


def load_catalog(token):
    catalog = []
    projects = fetch_projects(token)
    for project in projects:
        level1 = text_of(project.get("title")) or "项目"
        ticket = project_id(project)
        children = project_children(project)
        log("catalog", "一级=" + level1 + " children=" + str(len(children)))
        for child in children:
            if not isinstance(child, dict):
                continue
            level2 = text_of(child.get("title")) or "子项"
            child_id = text_of(child.get("_id"))
            use_ticket = text_of(child.get("ticket_id")) or ticket
            if not use_ticket or not child_id:
                log("catalog", "跳过无编号 " + level1 + "-" + level2)
                continue
            try:
                skus = fetch_skus(token, use_ticket, child_id)
            except Exception as err:
                log("catalog", "规格失败 " + level1 + "-" + level2 + " err=" + str(err))
                continue
            for index, sku in enumerate(skus):
                if not isinstance(sku, dict):
                    continue
                level3 = text_of(sku.get("title")) or "规格"
                catalog.append({
                    "level1": level1,
                    "level2": level2,
                    "level3": level3,
                    "name": level1 + "-" + level2 + "-" + level3,
                    "ticket_id": use_ticket,
                    "child_id": child_id,
                    "sku_id": sku_id(sku, index),
                    "inventory": as_int(sku.get("inventory")),
                    "started": is_started(sku),
                })
    log("catalog", "specs=" + str(len(catalog)))
    return catalog


def format_row(index, row):
    started = "是" if row["started"] else "否"
    return str(index) + ". " + row["name"] + " （库存数：" + str(row["inventory"]) + "  是否开始：" + started + "）"


def filter_catalog(catalog, expr):
    keys = [part.strip() for part in expr.split("|") if part.strip()]
    if not keys:
        return list(catalog)
    picked = []
    for row in catalog:
        for key in keys:
            if key in row["name"]:
                picked.append(row)
                break
    return picked


def parse_choice(text, size):
    raw = text.replace("，", ",").replace("、", ",").strip()
    if raw.lower() in ("a", "all", "全部"):
        return list(range(size))
    indexes = []
    for part in raw.replace(",", " ").split():
        if "-" in part:
            left, right = part.split("-", 1)
            start = int(left)
            end = int(right)
            if start > end:
                start, end = end, start
            for number in range(start, end + 1):
                indexes.append(number - 1)
        else:
            indexes.append(int(part) - 1)
    chosen = []
    for index in indexes:
        if index < 0 or index >= size:
            raise ValueError("序号超出范围：" + str(index + 1))
        if index not in chosen:
            chosen.append(index)
    if not chosen:
        raise ValueError("没有选择项目")
    return chosen


def list_from(res):
    if isinstance(res, list):
        return res
    if not isinstance(res, dict):
        return []
    data = res.get("data")
    if isinstance(data, list):
        return data
    if isinstance(data, dict) and isinstance(data.get("data"), list):
        return data.get("data")
    return []


def fetch_orders(token):
    res = post(CLIENT_DB, {
        "command": {
            "$db": [
                {"$method": "collection", "$param": ["my-order"]},
                {"$method": "where", "$param": ["uid==$cloudEnv_uid&& state==0"]},
                {"$method": "field", "$param": [
                    "ticket.title as title,commission,commissionTime,nowtime,state,ticketChild.title as ticketChildTitle,ticketChildList.title as ticketChildListTtitle"
                ]},
                {"$method": "orderBy", "$param": ["_id desc"]},
                {"$method": "skip", "$param": [0]},
                {"$method": "limit", "$param": [10]},
                {"$method": "get", "$param": []},
            ]
        },
        "clientInfo": client_info(),
        "uniIdToken": token,
    }, "my-order")
    if auth_failed(res):
        raise RuntimeError("登录已失效")
    code = res.get("code")
    if code not in (None, 0, 200) and not list_from(res):
        raise RuntimeError(text_of(res.get("message") or res.get("errMsg")) or "获取订单失败")
    return [row for row in list_from(res) if isinstance(row, dict)]


def order_line(index, row):
    title = text_of(row.get("title")) or "项目"
    child = text_of(row.get("ticketChildTitle")) or "子项"
    sku = text_of(row.get("ticketChildListTtitle") or row.get("ticketChildListTitle")) or "规格"
    commission = row.get("commission")
    extra = ""
    if commission not in (None, ""):
        extra = " 佣金=" + text_of(commission)
    return str(index) + ". " + title + "-" + child + "-" + sku + extra + " state=" + text_of(row.get("state"))


def print_orders(token, reason):
    try:
        orders = fetch_orders(token)
    except Exception as err:
        log("order", reason + " 获取当前订单失败 err=" + str(err))
        if "登录" in str(err):
            raise
        return
    log("order", reason + " 当前待处理订单 " + str(len(orders)) + " 笔")
    if not orders:
        return
    for index, row in enumerate(orders, 1):
        log("order", order_line(index, row))


def insert_order(token, row):
    res = call(token, "order/insert", {
        "ticket_id": row["ticket_id"],
        "ticketChild_id": row["child_id"],
        "ticketChildList_id": row["sku_id"],
        "iDCards": [],
    })
    if auth_failed(res):
        raise RuntimeError("登录已失效")
    code = res.get("code")
    message = text_of(res.get("message"))
    ok = code == 200 or ("成功" in message and "失败" not in message)
    log("grab", "name=" + row["name"] + " code=" + str(code) + " ok=" + str(ok) + " msg=" + message)
    return ok, message or ("成功" if ok else "未成功")


def load_wxpusher():
    if not WXPUSHER_FILE.exists():
        log("push", "没有 .wxpusher，跳过推送")
        return "", ""
    lines = [line.strip() for line in WXPUSHER_FILE.read_text("utf-8").splitlines() if line.strip()]
    if len(lines) < 2:
        log("push", ".wxpusher 需要两行：appToken 和 UID")
        return "", ""
    return lines[0], lines[1]


def push_grabbed(row, done, goal, message):
    app_token, uid = load_wxpusher()
    if not app_token or not uid:
        return
    name = row["name"]
    now = datetime.now().strftime("%m-%d %H:%M:%S")
    summary = ("抢到了 " + name)[:100]
    content = "\n".join([
        "进度 " + str(done) + "/" + str(goal),
        "项目 " + name,
        "返回 " + (message or "成功"),
        "时间 " + now,
    ])
    body = compact({
        "appToken": app_token,
        "content": content,
        "summary": summary,
        "contentType": 1,
        "uids": [uid],
    })
    request = urllib.request.Request(
        WXPUSHER_URL,
        data=body.encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=15, context=ssl.create_default_context()) as response:
            text = response.read().decode("utf-8", "replace")
            http = response.status
    except urllib.error.HTTPError as err:
        text = err.read().decode("utf-8", "replace")
        http = err.code
    except Exception as err:
        log("push", "推送失败 name=" + name + " err=" + str(err))
        return
    code = ""
    msg = text[:180].replace("\n", " ")
    try:
        res = json.loads(text)
        code = str(res.get("code"))
        msg = text_of(res.get("msg")) or msg
    except (TypeError, ValueError):
        pass
    log("push", "http=" + str(http) + " code=" + code + " msg=" + msg + " name=" + name)


def refresh_selected(token, selected):
    groups = {}
    for row in selected:
        groups.setdefault((row["ticket_id"], row["child_id"]), []).append(row)
    for (ticket_id, child_id), rows in groups.items():
        skus = fetch_skus(token, ticket_id, child_id)
        by_id = {}
        for index, sku in enumerate(skus):
            if isinstance(sku, dict):
                by_id[sku_id(sku, index)] = sku
        for row in rows:
            sku = by_id.get(row["sku_id"])
            if sku is None:
                row["missing"] = True
                continue
            row["missing"] = False
            row["inventory"] = as_int(sku.get("inventory"))
            row["started"] = is_started(sku)


def monitor(token, selected, goal):
    done = 0
    log("monitor", "开始 selected=" + str(len(selected)) + " goal=" + str(goal) + " interval=" + str(POLL_SEC))
    print("每 " + str(POLL_SEC) + " 秒查一次。已开放且库存大于 0 才抢，抢满 " + str(goal) + " 单后结束。Ctrl+C 停止。", flush=True)
    while done < goal:
        try:
            refresh_selected(token, selected)
        except Exception as err:
            log("monitor", "刷新失败 err=" + str(err))
            if "登录" in str(err):
                print("登录已失效，请重新运行并配置 token。", flush=True)
                return
            print("本轮刷新失败，" + str(POLL_SEC) + " 秒后继续。", flush=True)
            time.sleep(POLL_SEC)
            continue
        try:
            print_orders(token, "定期")
        except Exception as err:
            log("order", "err=" + str(err))
            if "登录" in str(err):
                print("登录已失效，请重新运行并配置 token。", flush=True)
                return
        for row in selected:
            if row.get("missing"):
                log("monitor", row["name"] + " 本次列表里没有这个规格")
                continue
            ready = row["started"] and row["inventory"] > 0
            if not ready:
                log("monitor", row["name"] + " 库存数=" + str(row["inventory"]) + " 是否开始=" + ("是" if row["started"] else "否") + " 等待 " + str(done) + "/" + str(goal))
                continue
            try:
                ok, message = insert_order(token, row)
            except Exception as err:
                log("monitor", row["name"] + " 抢单失败 err=" + str(err))
                if "登录" in str(err):
                    print("登录已失效，请重新运行并配置 token。", flush=True)
                    return
                continue
            if ok:
                done = done + 1
                log("grab", "抢到了 " + str(done) + "/" + str(goal) + " " + row["name"] + " " + message)
                push_grabbed(row, done, goal, message)
                try:
                    print_orders(token, "抢到了")
                except Exception as err:
                    log("order", "err=" + str(err))
                    if "登录" in str(err):
                        print("登录已失效，请重新运行并配置 token。", flush=True)
                        return
                if done >= goal:
                    log("monitor", "已抢满 " + str(done) + "/" + str(goal) + "，结束")
                    print("已抢满 " + str(goal) + " 单，结束监控。", flush=True)
                    return
            else:
                log("grab", "未抢到 " + row["name"] + " " + message + "，" + str(POLL_SEC) + " 秒后重试 " + str(done) + "/" + str(goal))
        time.sleep(POLL_SEC)


def pick_token(obj):
    if isinstance(obj, dict):
        value = obj.get("token")
        if isinstance(value, str) and value.startswith("eyJ") and value.count(".") == 2:
            return value
        nested = obj.get("newToken")
        if isinstance(nested, dict):
            found = pick_token(nested)
            if found:
                return found
        result = obj.get("result")
        if isinstance(result, dict):
            found = pick_token(result)
            if found:
                return found
    return ""


def login_by_code(code):
    log("login", "开始用授权码换登录态 codeLen=" + str(len(code)))
    res = post(UNI_ID, {
        "method": "loginByWeixin",
        "params": [{"code": code}],
        "clientInfo": client_info(),
    }, "loginByWeixin")
    err = res.get("errCode")
    token = pick_token(res)
    if token and err in (0, "0", None):
        return token
    message = text_of(res.get("errMsg") or res.get("message")) or "授权失败"
    raise RuntimeError(message)


def code_from_text(text):
    raw = text.strip().strip('"').strip("'")
    if raw.lower().startswith("bearer "):
        raw = raw[7:].strip()
    found = re.search(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+", raw)
    if found and "code=" not in raw:
        return "token", found.group(0)
    candidate = raw
    if "://" not in candidate and "code=" in candidate:
        candidate = "https://1278.liaowenhui.top/?" + candidate.lstrip("?")
    if "://" in candidate:
        parsed = urllib.parse.urlparse(candidate)
        query = urllib.parse.parse_qs(parsed.query)
        if query.get("code") and query["code"][0] not in ("", "undefined"):
            return "code", urllib.parse.unquote(query["code"][0])
        if parsed.fragment and "code=" in parsed.fragment:
            frag = parsed.fragment.split("?", 1)[-1]
            query = urllib.parse.parse_qs(frag)
            if query.get("code") and query["code"][0] not in ("", "undefined"):
                return "code", urllib.parse.unquote(query["code"][0])
    if found:
        return "token", found.group(0)
    if "://" in raw or raw.startswith("tk-callback") or "NoSuchKey" in raw:
        return "", ""
    if raw and " " not in raw and 8 <= len(raw) <= 128 and re.fullmatch(r"[0-9A-Za-z_-]+", raw):
        return "code", raw
    return "", ""


def save_token(token):
    nick = check_login(token)
    TOKEN_FILE.write_text(token, "utf-8")
    log("token", "已保存 tokenLen=" + str(len(token)) + " nick=" + nick)
    print("已登录：" + nick, flush=True)
    return token


def scan_login():
    print("微信扫码会直接打开回调地址，地址栏里不会带 code，所以换不到 token。", flush=True)
    print("请在插件里先点「微信授权登录」，再点「发到文件传输助手」。", flush=True)
    print("把文件传输助手里那条登录态粘贴到下面。输入 q 取消。", flush=True)
    while True:
        pasted = input("登录态> ").strip()
        if pasted.lower() in ("q", "quit", "exit"):
            raise RuntimeError("已取消登录")
        kind, value = code_from_text(pasted)
        if not value:
            print("没有识别到登录态。请粘贴文件传输助手里的那一整条。输入 q 取消。", flush=True)
            continue
        try:
            token = value if kind == "token" else login_by_code(value)
            return save_token(token)
        except RuntimeError as err:
            log("login", "失败 err=" + str(err))
            print("登录失败：" + str(err), flush=True)
            print("可以再粘贴一次。输入 q 取消。", flush=True)


def read_token():
    saved = ""
    if TOKEN_FILE.exists():
        saved = TOKEN_FILE.read_text("utf-8").strip()
    print("登录方式：粘贴文件传输助手里的登录态；输入 s 查看获取方法；直接回车沿用已保存的。", flush=True)
    if saved:
        print("已有 token，长度 " + str(len(saved)) + "。", flush=True)
    entered = input("token> ").strip().strip('"').strip("'")
    if entered.lower() == "s":
        return scan_login()
    if not entered and saved:
        return save_token(saved)
    kind, value = code_from_text(entered)
    if kind == "code" and value:
        return save_token(login_by_code(value))
    if kind == "token" and value:
        return save_token(value)
    raise RuntimeError("没有 token。输入 s 查看获取方法。")


def print_help():
    print("命令：", flush=True)
    print("  h              帮助", flush=True)
    print("  l              显示当前列表", flush=True)
    print("  f 关键词       过滤当前列表，多个用 | 分开", flush=True)
    print("                 例：f 飞猪800-160|同程800-160", flush=True)
    print("  f              清除过滤，回到全部", flush=True)
    print("  s 序号         选择当前列表里的项目", flush=True)
    print("                 例：s 1,3    s 2-4    s a", flush=True)
    print("  n 数量         设置要抢的单数，抢满后结束。例：n 3", flush=True)
    print("  g              按已设置的单数开始抢，默认 1 单", flush=True)
    print("  g 数量         设置单数并开始。例：g 3", flush=True)
    print("  o              查看当前待处理订单", flush=True)
    print("  r              重新获取列表", flush=True)
    print("  login          从文件传输助手粘贴新的登录态", flush=True)
    print("  q              退出", flush=True)


def print_rows(rows):
    if not rows:
        print("当前列表是空的。", flush=True)
        return
    for index, row in enumerate(rows, 1):
        print(format_row(index, row), flush=True)


def main():
    print("票务抢单。先配置 token，列出全部三级项目后输入命令。输入 h 查看帮助。", flush=True)
    token = read_token()
    print("正在获取全部项目……", flush=True)
    try:
        catalog = load_catalog(token)
    except Exception as err:
        log("main", "获取项目失败 err=" + str(err))
        print("获取项目失败：" + str(err) + "。输入 r 重试，或 q 退出。", flush=True)
        catalog = None
    if catalog is None:
        catalog = []
    elif not catalog:
        print("没有读到规格。输入 r 重试，或 q 退出。", flush=True)
    expr = ""
    shown = list(catalog)
    selected = []
    goal = 1
    print("全部项目 " + str(len(catalog)) + " 个。输入 h 查看命令。", flush=True)
    print_rows(shown)
    while True:
        try:
            raw = input("命令> ").strip()
        except EOFError:
            print("已退出。", flush=True)
            return
        if raw == "":
            continue
        parts = raw.split(None, 1)
        cmd = parts[0].lower()
        arg = parts[1].strip() if len(parts) > 1 else ""
        if cmd in ("h", "help", "?"):
            print_help()
        elif cmd == "l":
            title = "过滤「" + expr + "」" if expr else "全部"
            print(title + " " + str(len(shown)) + " 个：", flush=True)
            print_rows(shown)
        elif cmd == "f":
            expr = arg
            shown = filter_catalog(catalog, expr)
            log("filter", "expr=" + expr + " shown=" + str(len(shown)))
            if expr:
                print("过滤「" + expr + "」" + str(len(shown)) + " 个：", flush=True)
            else:
                print("已清除过滤，全部 " + str(len(shown)) + " 个：", flush=True)
            print_rows(shown)
        elif cmd == "s":
            if not arg:
                print("用法：s 1,3    s 2-4    s a", flush=True)
                continue
            if not shown:
                print("当前列表是空的。先用 f 调整过滤，或用 r 重新获取。", flush=True)
                continue
            try:
                indexes = parse_choice(arg, len(shown))
            except ValueError as err:
                print(str(err), flush=True)
                continue
            selected = [shown[index] for index in indexes]
            log("select", "count=" + str(len(selected)))
            print("已选 " + str(len(selected)) + " 个。当前抢 " + str(goal) + " 单，输入 g 开始。", flush=True)
            for row in selected:
                print(row["name"], flush=True)
        elif cmd == "o":
            try:
                print_orders(token, "手动")
            except RuntimeError as err:
                print(str(err), flush=True)
        elif cmd == "n":
            if not arg:
                print("当前抢 " + str(goal) + " 单。用法：n 3", flush=True)
                continue
            try:
                goal = int(arg)
            except ValueError:
                print("单数要是正整数，例如 n 3", flush=True)
                continue
            if goal < 1:
                goal = 1
                print("单数至少为 1。", flush=True)
            log("goal", "goal=" + str(goal))
            print("抢满 " + str(goal) + " 单后结束。", flush=True)
        elif cmd == "g":
            if arg:
                try:
                    goal = int(arg)
                except ValueError:
                    print("单数要是正整数，例如 g 3", flush=True)
                    continue
                if goal < 1:
                    print("单数至少为 1。", flush=True)
                    continue
            if not selected:
                print("还没有选择项目。先用 s 选择，例如 s 1,3", flush=True)
                continue
            print("已选 " + str(len(selected)) + " 个，抢满 " + str(goal) + " 单后结束。", flush=True)
            try:
                monitor(token, selected, goal)
            except KeyboardInterrupt:
                log("monitor", "已停止")
                print("已停止监控，回到命令。输入 h 查看命令。", flush=True)
            except Exception as err:
                log("monitor", "监控中断 err=" + str(err))
                print("监控中断：" + str(err) + "。已回到命令，可再次输入 g。", flush=True)
        elif cmd == "r":
            print("正在重新获取全部项目……", flush=True)
            try:
                catalog = load_catalog(token)
            except Exception as err:
                log("reload", "err=" + str(err))
                print("重新获取失败：" + str(err), flush=True)
                continue
            shown = filter_catalog(catalog, expr)
            selected = []
            log("reload", "catalog=" + str(len(catalog)) + " shown=" + str(len(shown)))
            print("全部 " + str(len(catalog)) + " 个，当前列表 " + str(len(shown)) + " 个。之前的选择已清空。", flush=True)
            print_rows(shown)
        elif cmd == "login":
            token = scan_login()
        elif cmd in ("q", "quit", "exit"):
            print("已退出。", flush=True)
            return
        else:
            print("未知命令。输入 h 查看命令。", flush=True)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("已停止。", flush=True)
    except Exception as err:
        log("main", "err=" + str(err))
        print("失败：" + str(err), flush=True)
