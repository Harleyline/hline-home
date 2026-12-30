#!/usr/bin/env python3
"""
每日自动更新 HLine LIVE 右下角资讯中心配置（live-notice.json）：
- 自动拉取当天 CCTV-6 电影频道晚间排片（若外部接口临时波动则保留现有卡片，绝不破坏 JSON）
- 自动保留仓库中手动维护的「系统公告」卡片（tone == "notice"）
"""
import datetime
import json
import os
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NOTICE_PATH = os.path.join(ROOT, "live-notice.json")
TZ_CN = datetime.timezone(datetime.timedelta(hours=8))


def fetch_json(url: str, timeout: int = 10):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 HLineLiveBot/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8", errors="ignore"))


def fetch_cctv6_tonight(today_str: str):
    """从央视官方公开节目单接口获取今日 CCTV-6 18:00-23:30 电影排片。"""
    url = f"https://api.cntv.cn/epg/epginfo?c=cctv6&d={today_str}"
    try:
        data = fetch_json(url)
        programs = data.get("cctv6", {}).get("program", [])
        picks = []
        for p in programs:
            title = (p.get("t") or "").strip()
            st = (p.get("showTime") or "").strip()
            if not title or not st:
                continue
            # 精选晚间 18:00 之后的影片/大片栏目
            if st >= "18:00" and st <= "23:30" and len(title) >= 2:
                if any(skip in title for skip in ("中国电影报道", "今日影评", "蓝羽会客厅", "电影全解码", "阳光开奖", "福利彩票", "微光的回应", "微光时刻")):
                    continue
                picks.append(f"{st} {title}")
        if picks:
            first_time, first_name = picks[0].split(" ", 1)
            return {
                "id": f"movie-{today_str}",
                "badge": "今晚电影",
                "tone": "movie",
                "channel": "CCTV-6 电影",
                "startTime": first_time,
                "programTitle": first_name,
                "title": f"CCTV-6 今晚影单（{today_str[4:6]}/{today_str[6:8]}）",
                "body": " · ".join(picks[:3]),
            }
    except Exception as e:
        print(f"[warn] CCTV-6 EPG fetch skipped: {e}")
    return None


def main():
    now_cn = datetime.datetime.now(TZ_CN)
    today_str = now_cn.strftime("%Y%m%d")

    existing = {}
    if os.path.isfile(NOTICE_PATH):
        with open(NOTICE_PATH, "r", encoding="utf-8") as f:
            existing = json.load(f)

    old_cards = existing.get("cards", [])
    # 保留所有手动维护的公告卡片与非电影卡片
    notice_cards = [c for c in old_cards if c.get("tone") == "notice"]
    other_cards = [c for c in old_cards if c.get("tone") not in ("movie", "notice")]
    old_movie_cards = [c for c in old_cards if c.get("tone") == "movie"]

    movie_card = fetch_cctv6_tonight(today_str)
    new_cards = []
    if movie_card:
        new_cards.append(movie_card)
    elif old_movie_cards:
        new_cards.extend(old_movie_cards[:1])
    new_cards.extend(other_cards)
    new_cards.extend(notice_cards)

    if new_cards:
        existing["cards"] = new_cards
        existing.setdefault("rotateSec", 8)
        with open(NOTICE_PATH, "w", encoding="utf-8") as f:
            json.dump(existing, f, ensure_ascii=False, indent=2)
            f.write("\n")
        print(f"[ok] live-notice.json updated with {len(new_cards)} cards for {today_str}")


if __name__ == "__main__":
    main()
