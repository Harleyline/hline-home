#!/usr/bin/env python3
"""
每日自动生成 HLine LIVE 互动资讯中心配置（live-notice.json）：
- 通过央视官方公开 EPG 接口（api.cntv.cn）自动抓取当日晚间黄金档真实节目单，生成 6~7 张互动卡片
  （前端首页固定展示 5 张，其余作为替补池：用户隐藏任意一张后自动补位）
- 覆盖：系统公告（置顶可隐藏）+ CCTV-6 今晚电影 + CCTV-5 体育赛事 + CCTV-8 黄金剧场
  + CCTV-9 高清纪录 + CCTV-13 实时新闻 + CCTV-2 财经焦点
- 所有带晚间开播时间的卡片均附带 startTime / programTitle，支持遥控器 OK 一键预约到点换台
"""
import datetime
import json
import os
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NOTICE_PATH = os.path.join(ROOT, "live-notice.json")
TZ_CN = datetime.timezone(datetime.timedelta(hours=8))

SKIP_KEYWORDS = (
    "中国电影报道", "今日影评", "蓝羽会客厅", "电影全解码", "阳光开奖",
    "福利彩票", "微光的回应", "微光时刻", "广告", "天气预报", "星推荐",
)


def fetch_json(url: str, timeout: int = 10):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 HLineLiveBot/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8", errors="ignore"))


def fetch_cntv_evening(cid: str, today_str: str, min_time: str = "18:30", max_time: str = "23:30"):
    """抓取央视指定频道晚间精选节目列表，返回 [(showTime, title), ...]。"""
    url = f"https://api.cntv.cn/epg/epginfo?c={cid}&d={today_str}"
    try:
        data = fetch_json(url)
        programs = data.get(cid, {}).get("program", [])
        picks = []
        for p in programs:
            title = (p.get("t") or "").strip()
            st = (p.get("showTime") or "").strip()
            if not title or not st:
                continue
            if min_time <= st <= max_time and len(title) >= 2:
                if any(k in title for k in SKIP_KEYWORDS):
                    continue
                picks.append((st, title))
        return picks
    except Exception as e:
        print(f"[warn] {cid} EPG fetch skipped: {e}")
        return []


def build_channel_card(
    today_str: str,
    md_label: str,
    cid: str,
    card_id_prefix: str,
    badge: str,
    tone: str,
    channel_name: str,
    title_tpl: str,
    fallback_title: str,
    fallback_body: str,
    min_time: str = "18:30",
):
    picks = fetch_cntv_evening(cid, today_str, min_time=min_time)
    if picks:
        first_time, first_name = picks[0]
        summary = " · ".join(f"{t} {n}" for t, n in picks[:2])
        return {
            "id": f"{card_id_prefix}-{today_str}",
            "badge": badge,
            "tone": tone,
            "channel": channel_name,
            "startTime": first_time,
            "programTitle": first_name,
            "dismissible": True,
            "title": title_tpl.format(md=md_label, first=first_name),
            "body": f"{summary} · 按 OK 预约开播换台或一键直达观看。",
        }
    return {
        "id": f"{card_id_prefix}-{today_str}",
        "badge": badge,
        "tone": tone,
        "channel": channel_name,
        "dismissible": True,
        "title": fallback_title,
        "body": fallback_body,
    }


def main():
    now_cn = datetime.datetime.now(TZ_CN)
    today_str = now_cn.strftime("%Y%m%d")
    md_label = now_cn.strftime("%m/%d")

    existing = {}
    if os.path.isfile(NOTICE_PATH):
        with open(NOTICE_PATH, "r", encoding="utf-8") as f:
            existing = json.load(f)

    old_cards = existing.get("cards", [])
    # 保留手动维护的系统公告与商业推广卡
    notice_cards = [c for c in old_cards if c.get("tone") == "notice"]
    ad_cards = [c for c in old_cards if c.get("tone") == "ad"]

    if not notice_cards:
        notice_cards = [{
            "id": "notice-v150",
            "badge": "系统公告",
            "tone": "notice",
            "pinned": True,
            "dismissible": True,
            "title": "HLine LIVE v1.5.0 焕新升级",
            "body": "全新全屏直播毛玻璃选台、三栏设置中心与互动资讯卡已上线。按 OK 可隐藏公告，替补卡自动补位。",
        }]

    # 自动生成 6 张每日真实节目互动卡（加上 1 张公告 = 7 张池，首页常驻展示 5 张，隐藏任意一张自动补位）
    generated = [
        build_channel_card(
            today_str, md_label, "cctv6", "movie", "今晚电影", "movie", "CCTV-6 电影",
            "CCTV-6 今晚影单（{md}）",
            f"CCTV-6 晚间影院（{md_label}）",
            "锁定 CCTV-6 电影频道晚间黄金档与深夜影院，按 OK 一键直达观看。",
            min_time="18:30",
        ),
        build_channel_card(
            today_str, md_label, "cctv5", "sport", "体坛焦点", "sport", "CCTV-5 体育",
            "CCTV-5 晚间赛事（{md}）",
            f"CCTV-5 体育直播（{md_label}）",
            "精选热门体育赛事直播与体坛快讯全天放送，按 OK 一键直达体育频道。",
            min_time="18:00",
        ),
        build_channel_card(
            today_str, md_label, "cctv8", "drama", "黄金剧场", "movie", "CCTV-8 电视剧",
            "CCTV-8 晚间热剧（{md}）",
            f"CCTV-8 黄金强档（{md_label}）",
            "口碑热播大剧每晚多集连播，高清零广告直达，按 OK 立即观看。",
            min_time="19:00",
        ),
        build_channel_card(
            today_str, md_label, "cctv9", "doc", "高清纪录", "news", "CCTV-9 纪录",
            "CCTV-9 精选纪录（{md}）",
            f"CCTV-9 人文自然大片（{md_label}）",
            "精选高清自然地理与历史人文纪录片晚间展播，按 OK 一键直达。",
            min_time="19:00",
        ),
        build_channel_card(
            today_str, md_label, "cctv13", "news", "新闻直达", "news", "CCTV-13 新闻",
            "CCTV-13 今晚要闻（{md}）",
            f"实时新闻联播与整点资讯（{md_label}）",
            "24 小时滚动国内外要闻与突发直播，按 OK 键一键直达新闻频道。",
            min_time="19:00",
        ),
        build_channel_card(
            today_str, md_label, "cctv2", "finance", "财经焦点", "sport", "CCTV-2 财经",
            "CCTV-2 财经前瞻（{md}）",
            f"CCTV-2 全球市场动态（{md_label}）",
            "第一时间掌握海内外财经动态、科技与消费产业深度报道，按 OK 一键切换。",
            min_time="19:30",
        ),
    ]

    new_cards = notice_cards + generated + ad_cards
    existing["badge"] = notice_cards[0].get("badge", "系统公告")
    existing["title"] = notice_cards[0].get("title", "HLine LIVE")
    existing["body"] = notice_cards[0].get("body", "")
    existing["rotateSec"] = existing.get("rotateSec", 8)
    existing["updatedAt"] = now_cn.strftime("%Y-%m-%d %H:%M")
    existing["cards"] = new_cards

    with open(NOTICE_PATH, "w", encoding="utf-8") as f:
        json.dump(existing, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"[ok] live-notice.json updated with {len(new_cards)} cards for {today_str}")


if __name__ == "__main__":
    main()
