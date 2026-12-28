#!/usr/bin/env python3
"""운영진이 관측한 상품 가격 CSV를 검사하고 서버에 등록한다. 사용법은 deploy/README.md에 있다.

기본은 검사만 하고 네트워크를 쓰지 않는다. --apply를 붙여야 보낸다.
토큰은 환경변수 ADMIN_TOKEN으로만 받고 어디에도 출력하지 않는다.
종료 코드: 0 성공, 1 실패, 2 명령을 잘못 씀
"""

import argparse
import csv
import datetime
import http.client
import json
import os
import re
import sys
import unicodedata
import urllib.error
import urllib.parse
import urllib.request

API_PATH = "/internal/admin/price-records"
MAX_ITEMS = 500
MAX_PRICE = 100_000_000
MAX_BRAND_LENGTH = 100
MAX_NAME_LENGTH = 200
FIRST_DAY = datetime.date(2020, 1, 1)
KOREA = datetime.timezone(datetime.timedelta(hours=9))
TIMEOUT_SECONDS = 90  # 서버의 요청 제한(60초)과 첫 요청의 시작 시간보다 길게 둔다

BRAND = "브랜드"
NAME = "상품명"
OBSERVED_AT = "관측 일시"
SALE_PRICE = "판매가"
COUPON_PRICE = "쿠폰 적용가"
REQUIRED_COLUMNS = (BRAND, NAME, OBSERVED_AT, SALE_PRICE)

# 서버가 상품명을 정리할 때 공백으로 보는 글자들 (ProductText)
WHITESPACES = re.compile("[\t-\r \x85\xa0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+")
# 시간대가 붙은 시각은 한국 날짜가 달라질 수 있어 받지 않는다
OBSERVED_AT_FORMAT = re.compile(
    r"([0-9]{4}-[0-9]{2}-[0-9]{2})(?:[ T](?:[01]?[0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?)?"
)


# 서버가 잘린 이름으로 보는 끝 표기 (TruncatedName)
ELLIPSIS = re.compile(r"(?:\.\.|[…⋯]\.?)\Z")


class ImportFailure(Exception):
    """사용자에게 그대로 보여 줄 실패 이유. 토큰을 넣지 않는다."""


def normalize(text):
    return WHITESPACES.sub(" ", unicodedata.normalize("NFC", text)).strip(" ")


def read_rows(path):
    """(줄 번호, 칸 목록)들. 따옴표 안에서 줄이 바뀌면 시작한 줄의 번호를 쓴다."""
    rows = []
    try:
        with open(path, encoding="utf-8-sig", newline="") as file:
            reader = csv.reader(file, strict=True)
            start = 1
            for cells in reader:
                if any(normalize(cell) for cell in cells):
                    rows.append((start, cells))
                start = reader.line_num + 1
    except UnicodeDecodeError:
        raise ImportFailure("UTF-8 파일이 아닙니다. 'CSV UTF-8' 형식으로 다시 저장하세요.") from None
    except csv.Error:
        raise ImportFailure(f"{start}번째 줄부터 CSV 형식이 틀렸습니다. 따옴표가 닫혔는지 확인하세요.") from None
    except OSError as e:
        raise ImportFailure(f"파일을 읽을 수 없습니다: {e.strerror}") from None
    return rows


def find_columns(header):
    names = [normalize(cell) for cell in header]
    problems = [f"필요한 열이 없습니다: {name}" for name in REQUIRED_COLUMNS if name not in names]
    problems += [
        f"같은 이름의 열이 두 개 이상입니다: {name}"
        for name in (*REQUIRED_COLUMNS, COUPON_PRICE)
        if names.count(name) > 1
    ]
    if problems:
        raise ImportFailure("\n".join(problems))
    return {name: index for index, name in enumerate(names)}


def parse_text(column, text, max_length, problems):
    if not text:
        problems.append(f"{column} 값이 비어 있습니다")
    # 서버는 UTF-16 단위로 길이를 센다
    elif len(text.encode("utf-16-le")) // 2 > max_length:
        problems.append(f"{column} 값이 {max_length}자를 넘습니다")
    elif "\0" in text:
        problems.append(f"{column} 값에 사용할 수 없는 문자가 있습니다")
    return text


def parse_price(column, text, problems):
    if not text:
        problems.append(f"{column} 값이 비어 있습니다")
    elif not re.fullmatch("[0-9]{1,18}", text):
        problems.append(f"{column} 값이 숫자가 아닙니다 (쉼표와 단위 없이 숫자만 씁니다)")
    elif not 1 <= int(text) <= MAX_PRICE:
        problems.append(f"{column} 값은 1 이상 {MAX_PRICE} 이하여야 합니다")
    else:
        return int(text)
    return None


def parse_day(text, problems):
    if not text:
        problems.append(f"{OBSERVED_AT} 값이 비어 있습니다")
        return None
    matched = OBSERVED_AT_FORMAT.fullmatch(text)
    try:
        day = datetime.date.fromisoformat(matched.group(1)) if matched else None
    except ValueError:
        day = None
    if day is None:
        problems.append(f"{OBSERVED_AT} 값이 틀렸습니다 (예: 2026-01-31 20:00)")
    elif not FIRST_DAY <= day <= datetime.datetime.now(KOREA).date():
        problems.append(f"{OBSERVED_AT} 날짜는 {FIRST_DAY}부터 오늘까지여야 합니다")
        return None
    return day


def parse_item(columns, cells):
    def value(column):
        return normalize(cells[columns[column]])

    problems = []
    brand = parse_text(BRAND, value(BRAND), MAX_BRAND_LENGTH, problems)
    name = parse_text(NAME, value(NAME), MAX_NAME_LENGTH, problems)
    if ELLIPSIS.search(name) and any(character.isalnum() for character in name):
        problems.append(f"{NAME} 끝이 잘려 있습니다. 전체 이름을 적으세요")
    day = parse_day(value(OBSERVED_AT), problems)
    sale_price = parse_price(SALE_PRICE, value(SALE_PRICE), problems)
    coupon_price = None
    if COUPON_PRICE in columns and value(COUPON_PRICE):
        coupon_price = parse_price(COUPON_PRICE, value(COUPON_PRICE), problems)
        if sale_price is not None and coupon_price is not None and coupon_price > sale_price:
            problems.append(f"{COUPON_PRICE} 값이 {SALE_PRICE}보다 큽니다")
    item = {
        "brand": brand,
        "name": name,
        "salePrice": sale_price,
        "couponPrice": coupon_price,
        "observedOn": day.isoformat() if day else None,
    }
    return item, problems


def load_items(path):
    """(줄 번호, 보낼 값)들. 틀린 줄이 있으면 모두 모아 한 번에 알려 준다."""
    rows = read_rows(path)
    if not rows:
        raise ImportFailure("파일이 비어 있습니다.")
    header = rows[0][1]
    columns = find_columns(header)
    items = []
    problems = []
    first_lines = {}
    for line, cells in rows[1:]:
        if len(cells) != len(header):
            problems.append(f"{line}번째 줄: 칸이 {len(cells)}개인데 제목 줄은 {len(header)}개입니다")
            continue
        item, item_problems = parse_item(columns, cells)
        key = (item["brand"], item["name"], item["observedOn"])
        if not item_problems and first_lines.setdefault(key, line) != line:
            item_problems.append(f"{first_lines[key]}번째 줄과 상품·날짜가 같습니다")
        problems += [f"{line}번째 줄: {problem}" for problem in item_problems]
        items.append((line, item))
    if problems:
        raise ImportFailure("\n".join(problems))
    if not items:
        raise ImportFailure("상품이 없습니다.")
    if len(items) > MAX_ITEMS:
        raise ImportFailure(f"상품이 {len(items)}개입니다. 한 번에 {MAX_ITEMS}개까지 보낼 수 있으니 파일을 나누세요.")
    return items


def api_url(base):
    """서버 주소를 확인하고 API 주소를 만든다. 토큰이 암호화되지 않은 채 나가지 않게 https만 받고, 내 컴퓨터만 예외다."""
    try:
        url = urllib.parse.urlsplit(base or "")
        host = url.hostname
        url.port  # 틀린 포트면 여기서 ValueError가 난다
    except ValueError:
        raise ImportFailure("--url 주소 형식이 틀렸습니다.") from None
    if not host or "@" in url.netloc or url.path not in ("", "/") or url.query or url.fragment:
        raise ImportFailure("--url에는 https://서버주소 까지만 적습니다.")
    is_local = url.scheme == "http" and host in ("localhost", "127.0.0.1", "::1")
    if url.scheme != "https" and not is_local:
        raise ImportFailure("--url은 https 주소여야 합니다 (http는 localhost만 됩니다).")
    return f"{url.scheme}://{url.netloc}{API_PATH}"


def read_token():
    token = os.environ.get("ADMIN_TOKEN", "").strip()
    if not token:
        raise ImportFailure("환경변수 ADMIN_TOKEN이 비어 있습니다.")
    # 헤더에 넣을 수 없는 값이면 http 모듈이 값을 그대로 담은 오류를 낸다
    if not re.fullmatch("[!-~]+", token):
        raise ImportFailure("환경변수 ADMIN_TOKEN에 사용할 수 없는 문자가 있습니다.")
    return token


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """다른 주소로 토큰을 보내지 않도록 리다이렉트를 따라가지 않는다. 3xx는 HTTPError가 된다."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def send(url, token, items):
    request = urllib.request.Request(
        url,
        method="PUT",
        data=json.dumps({"items": [item for _, item in items]}).encode(),
        headers={"Content-Type": "application/json", "X-Admin-Token": token},
    )
    # 환경변수의 프록시도 쓰지 않는다. http인 localhost 요청이면 토큰이 프록시에 보인다
    opener = urllib.request.build_opener(NoRedirect, urllib.request.ProxyHandler({}))
    try:
        with opener.open(request, timeout=TIMEOUT_SECONDS) as response:
            body = response.read()
    except urllib.error.HTTPError as e:
        raise ImportFailure(describe_error(e, items)) from None
    except (OSError, http.client.HTTPException) as e:
        raise ImportFailure(
            f"서버의 응답을 받지 못했습니다 ({type(e).__name__}). "
            "등록됐는지 알 수 없지만 같은 파일을 다시 보내도 됩니다."
        ) from None
    result = parse_json(body)
    counts = ("itemCount", "createdProductCount", "addedCount", "replacedCount", "unchangedCount")
    if not all(isinstance(result.get(name), int) for name in counts) or result["itemCount"] != len(items):
        raise ImportFailure("서버가 알 수 없는 응답을 줬습니다. 주소가 맞는지 확인하세요.")
    return result


def parse_json(body):
    try:
        parsed = json.loads(body)
    except ValueError:
        return {}
    return parsed if isinstance(parsed, dict) else {}


def describe_error(error, items):
    try:
        problem = parse_json(error.read())
    except (OSError, http.client.HTTPException):
        problem = {}
    lines = [f"서버가 거부했습니다: HTTP {error.code} {problem.get('code', '')} {problem.get('detail', '')}".rstrip()]
    if error.code == 401:
        lines.append("ADMIN_TOKEN이 이 서버의 값인지 확인하세요.")
    field_errors = problem.get("fieldErrors")
    for field_error in field_errors if isinstance(field_errors, list) else []:
        if not isinstance(field_error, dict):
            continue
        matched = re.fullmatch(r"items\[([0-9]{1,3})\]\.(\w+)", str(field_error.get("field")))
        if matched and int(matched.group(1)) < len(items):
            line = items[int(matched.group(1))][0]
            lines.append(f"{line}번째 줄: {matched.group(2)} - {field_error.get('reason')}")
    return "\n".join(lines)


def run(args):
    items = load_items(args.csv)
    days = [item["observedOn"] for _, item in items]
    coupon_count = sum(item["couponPrice"] is not None for _, item in items)
    # 열 이름이 달라 쿠폰가가 빠진 것을 보내기 전에 알아챌 수 있게 건수를 보여 준다
    print(f"검사 통과: {len(items)}개, 관측일 {min(days)} ~ {max(days)}, {COUPON_PRICE} {coupon_count}건")
    if not args.apply:
        print("보내지 않았습니다. 등록하려면 --url과 --apply를 붙이세요.")
        return
    result = send(api_url(args.url), read_token(), items)
    print(
        f"등록 완료: 새 상품 {result['createdProductCount']}개, 가격 추가 {result['addedCount']}건, "
        f"변경 {result['replacedCount']}건, 그대로 {result['unchangedCount']}건"
    )


def main():
    parser = argparse.ArgumentParser(description="운영진이 관측한 상품 가격 CSV를 검사하고 등록한다.")
    parser.add_argument("csv", help="CSV 파일 경로 (UTF-8)")
    parser.add_argument("--url", help="서버 주소. 예: https://서버주소")
    parser.add_argument("--apply", action="store_true", help="검사를 통과하면 서버에 보낸다")
    args = parser.parse_args()
    try:
        run(args)
    except ImportFailure as e:
        message = str(e)
        token = os.environ.get("ADMIN_TOKEN", "").strip()
        # 서버가 요청 헤더를 응답에 되돌려 줘도 토큰이 보이지 않게 한다
        print(message.replace(token, "***") if token else message, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
