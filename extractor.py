from __future__ import annotations
import re
from datetime import datetime, timezone, timedelta
from typing import Dict, Any, List, Tuple, Optional
from email.utils import parsedate_to_datetime


def parse_twitter_date(date_str: str) -> Tuple[datetime, str, int]:
    """
    Twitter formatındaki tarihi ('Wed Oct 14 12:00:00 +0000 2026')
    UTC datetime, ISO-8601 string ve epoch timestamp olarak döndürür.
    """
    if not date_str:
        now = datetime.now(timezone.utc)
        return now, now.isoformat(), int(now.timestamp())
    
    try:
        dt = parsedate_to_datetime(date_str)
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=timezone.utc)
        else:
            dt = dt.astimezone(timezone.utc)
    except Exception:
        try:
            # ISO format fallback
            dt = datetime.fromisoformat(date_str.replace("Z", "+00:00"))
        except Exception:
            dt = datetime.now(timezone.utc)

    return dt, dt.isoformat(), int(dt.timestamp())


def extract_media_from_media_list(media_list: List[Dict[str, Any]]) -> Tuple[List[str], List[str], List[Dict[str, Any]]]:
    """
    Twitter extended_entities / entities içindeki medya listesini tarayarak:
    - Yüksek kaliteli resim URL'leri listesi
    - En yüksek bitrate'li video URL'leri listesi
    - Zengin metadata içeren detaylı medya objeleri listesi döndürür.
    """
    images: List[str] = []
    videos: List[str] = []
    rich_media: List[Dict[str, Any]] = []

    for item in media_list:
        media_type = item.get("type", "")
        media_url_base = item.get("media_url_https", "")

        # Resim (Photo)
        if media_type == "photo" and media_url_base:
            # Orijinal / yüksek kalite URL
            orig_url = f"{media_url_base}?name=orig" if "?" not in media_url_base else media_url_base
            large_url = f"{media_url_base}?name=large" if "?" not in media_url_base else media_url_base
            
            images.append(media_url_base)
            
            sizes = item.get("sizes", {})
            large_size = sizes.get("large", {}) or sizes.get("medium", {})
            width = large_size.get("w")
            height = large_size.get("h")

            rich_media.append({
                "type": "photo",
                "url": media_url_base,
                "orig_url": orig_url,
                "large_url": large_url,
                "width": width,
                "height": height,
                "aspect_ratio": round(width / height, 2) if width and height else None
            })

        # Video veya Animasyonlu GIF
        elif media_type in ["video", "animated_gif"]:
            video_info = item.get("video_info", {})
            variants = video_info.get("variants", [])
            
            # Sadece mp4 formatındaki varyantları filtrele
            mp4_variants = [
                v for v in variants 
                if v.get("content_type") == "video/mp4" and v.get("url")
            ]
            
            best_video_url = None
            best_bitrate = -1
            all_mp4_links = []

            for var in mp4_variants:
                v_url = var.get("url")
                bitrate = var.get("bitrate", 0)
                all_mp4_links.append({"url": v_url, "bitrate": bitrate})
                if bitrate > best_bitrate:
                    best_bitrate = bitrate
                    best_video_url = v_url

            # Eğer bitrate belirtilmemişse ilk mp4'ü al
            if not best_video_url and mp4_variants:
                best_video_url = mp4_variants[0].get("url")

            if best_video_url:
                videos.append(best_video_url)

            # Video kapak görseli
            thumb_url = media_url_base
            duration_ms = video_info.get("duration_millis")
            aspect_ratio_data = video_info.get("aspect_ratio", [16, 9])
            aspect_ratio_str = f"{aspect_ratio_data[0]}:{aspect_ratio_data[1]}" if len(aspect_ratio_data) >= 2 else "16:9"

            rich_media.append({
                "type": media_type,
                "url": best_video_url,
                "thumbnail_url": thumb_url,
                "bitrate": best_bitrate,
                "duration_ms": duration_ms,
                "duration_sec": round(duration_ms / 1000, 1) if duration_ms else None,
                "aspect_ratio": aspect_ratio_str,
                "all_variants": all_mp4_links
            })

    # Tekrar eden linkleri temizle
    images = list(dict.fromkeys(images))
    videos = list(dict.fromkeys(videos))

    return images, videos, rich_media


def extract_card_info(card: Dict[str, Any]) -> Dict[str, Any]:
    """
    Tweet kartındaki (link önizlemesi, haber sitesi kapak görseli vb.) verileri çıkarır.
    """
    card_data = {
        "has_card": False,
        "title": None,
        "description": None,
        "domain": None,
        "url": None,
        "image_url": None
    }

    if not card:
        return card_data

    binding_values = card.get("legacy", {}).get("binding_values", [])
    if isinstance(binding_values, list):
        bv_dict = {}
        for item in binding_values:
            key = item.get("key")
            val = item.get("value", {})
            # Farklı değer tipleri (string_value, image_value, etc.)
            val_content = (
                val.get("string_value") or 
                val.get("image_value", {}).get("url") or 
                val.get("image_large_value", {}).get("url")
            )
            if key and val_content:
                bv_dict[key] = val_content
    elif isinstance(binding_values, dict):
        bv_dict = {
            k: v.get("string_value") or v.get("image_value", {}).get("url")
            for k, v in binding_values.items() if isinstance(v, dict)
        }
    else:
        bv_dict = {}

    if bv_dict:
        card_data["has_card"] = True
        card_data["title"] = bv_dict.get("title") or bv_dict.get("summary_title")
        card_data["description"] = bv_dict.get("description")
        card_data["domain"] = bv_dict.get("vanity_url") or bv_dict.get("domain")
        card_data["url"] = bv_dict.get("card_url") or bv_dict.get("url")
        card_data["image_url"] = (
            bv_dict.get("photo_image_full_size_large") or 
            bv_dict.get("thumbnail_image_large") or 
            bv_dict.get("thumbnail_image_original") or 
            bv_dict.get("summary_photo_image_large") or
            bv_dict.get("player_image_large")
        )

    return card_data


def extract_author_details(tweet: Dict[str, Any]) -> Dict[str, Any]:
    """Kullanıcı ve yazar bilgilerini detaylı olarak ayıklar."""
    user_result = tweet.get("core", {}).get("user_results", {}).get("result", {})
    user_legacy = user_result.get("legacy", {})
    user_core = user_result.get("core", {})

    name = user_legacy.get("name") or user_core.get("name") or ""
    screen_name = user_legacy.get("screen_name") or user_core.get("screen_name") or user_result.get("screen_name", "")
    
    # Yüksek çözünürlüklü profil görseli (_normal yerine _400x400 veya orijinal)
    profile_img = (
        user_legacy.get("profile_image_url_https") or 
        user_result.get("avatar", {}).get("image_url", "")
    )
    profile_img_large = profile_img.replace("_normal.", "_400x400.") if profile_img else ""

    is_verified = (
        user_legacy.get("verified", False) or 
        user_result.get("is_blue_verified", False)
    )

    return {
        "name": name,
        "username": screen_name,
        "screen_name": screen_name,
        "profile_image_url": profile_img,
        "profile_image_url_large": profile_img_large,
        "is_verified": is_verified,
        "followers_count": user_legacy.get("followers_count", 0),
        "author_url": f"https://x.com/{screen_name}" if screen_name else ""
    }


TURKISH_PROVINCES = [
    "Adana", "Adıyaman", "Afyonkarahisar", "Ağrı", "Aksaray", "Amasya", "Ankara", "Antalya",
    "Ardahan", "Artvin", "Aydın", "Balıkesir", "Bartın", "Batman", "Bayburt", "Bilecik",
    "Bingöl", "Bitlis", "Bolu", "Burdur", "Bursa", "Çanakkale", "Çankırı", "Çorum",
    "Denizli", "Diyarbakır", "Düzce", "Edirne", "Elazığ", "Erzincan", "Erzurum", "Eskişehir",
    "Gaziantep", "Giresun", "Gümüşhane", "Hakkari", "Hatay", "Iğdır", "Isparta", "İstanbul",
    "İzmir", "Kahramanmaraş", "Karabük", "Karaman", "Kars", "Kastamonu", "Kayseri", "Kırıkkale",
    "Kırklareli", "Kırşehir", "Kilis", "Kocaeli", "Konya", "Kütahya", "Malatya", "Manisa",
    "Mardin", "Mersin", "Muğla", "Muş", "Nevşehir", "Niğde", "Ordu", "Osmaniye",
    "Rize", "Sakarya", "Samsun", "Siirt", "Sinop", "Sivas", "Şanlıurfa", "Şırnak",
    "Tekirdağ", "Tokat", "Trabzon", "Tunceli", "Uşak", "Van", "Yalova", "Yozgat", "Zonguldak"
]

# İlçe -> (İl, İlçe) Hızlı Haritalama Havuzu
TURKISH_DISTRICT_MAP: Dict[str, Tuple[str, str]] = {
    # Adıyaman
    "kahta": ("Adıyaman", "Kahta"), "besni": ("Adıyaman", "Besni"), "golbasi": ("Adıyaman", "Gölbaşı"),
    "gerger": ("Adıyaman", "Gerger"), "sincik": ("Adıyaman", "Sincik"), "celikhan": ("Adıyaman", "Çelikhan"),
    "tut": ("Adıyaman", "Tut"), "samsat": ("Adıyaman", "Samsat"),
    # İstanbul
    "kadikoy": ("İstanbul", "Kadıköy"), "besiktas": ("İstanbul", "Beşiktaş"), "sisli": ("İstanbul", "Şişli"),
    "uskudar": ("İstanbul", "Üsküdar"), "bakirkoy": ("İstanbul", "Bakırköy"), "sariyer": ("İstanbul", "Sarıyer"),
    "fatih": ("İstanbul", "Fatih"), "beyoglu": ("İstanbul", "Beyoğlu"), "maltepe": ("İstanbul", "Maltepe"),
    "pendik": ("İstanbul", "Pendik"), "kartal": ("İstanbul", "Kartal"), "atasehir": ("İstanbul", "Ataşehir"),
    "beylikduzu": ("İstanbul", "Beylikdüzü"), "esenyurt": ("İstanbul", "Esenyurt"), "bagcilar": ("İstanbul", "Bağcılar"),
    "umraniye": ("İstanbul", "Ümraniye"), "zeytinburnu": ("İstanbul", "Zeytinburnu"), "kucukcekmece": ("İstanbul", "Küçükçekmece"),
    "basaksehir": ("İstanbul", "Başakşehir"), "tuzla": ("İstanbul", "Tuzla"), "silivri": ("İstanbul", "Silivri"),
    "catalca": ("İstanbul", "Çatalca"), "buyukcekmece": ("İstanbul", "Büyükçekmece"), "avcilar": ("İstanbul", "Avcılar"),
    "arnavutkoy": ("İstanbul", "Arnavutköy"), "sancaktepe": ("İstanbul", "Sancaktepe"), "sultanbeyli": ("İstanbul", "Sultanbeyli"),
    # Ankara
    "cankaya": ("Ankara", "Çankaya"), "kecioren": ("Ankara", "Keçiören"), "yenimahalle": ("Ankara", "Yenimahalle"),
    "mamak": ("Ankara", "Mamak"), "etimesgut": ("Ankara", "Etimesgut"), "sincan": ("Ankara", "Sincan"),
    "altindag": ("Ankara", "Altındağ"), "pursaklar": ("Ankara", "Pursaklar"), "polatli": ("Ankara", "Polatlı"),
    "beypazari": ("Ankara", "Beypazarı"), "kizilcahamam": ("Ankara", "Kızılcahamam"),
    # İzmir
    "karsiyaka": ("İzmir", "Karşıyaka"), "bornova": ("İzmir", "Bornova"), "cigli": ("İzmir", "Çiğli"),
    "buca": ("İzmir", "Buca"), "gaziemir": ("İzmir", "Gaziemir"), "urla": ("İzmir", "Urla"),
    "karabaglar": ("İzmir", "Karabağlar"), "bayrakli": ("İzmir", "Bayraklı"), "menemen": ("İzmir", "Menemen"),
    "torbali": ("İzmir", "Torbalı"), "cesme": ("İzmir", "Çeşme"), "aliaga": ("İzmir", "Aliağa"),
    "bergama": ("İzmir", "Bergama"), "seferihisar": ("İzmir", "Seferihisar"), "selcuk": ("İzmir", "Selçuk"),
    # Bursa
    "nilufer": ("Bursa", "Nilüfer"), "osmangazi": ("Bursa", "Osmangazi"), "yildirim": ("Bursa", "Yıldırım"),
    "mudanya": ("Bursa", "Mudanya"), "gemlik": ("Bursa", "Gemlik"), "inegol": ("Bursa", "İnegöl"),
    "orhangazi": ("Bursa", "Orhangazi"), "karacabey": ("Bursa", "Karacabey"), "iznik": ("Bursa", "İznik"),
    # Antalya
    "muratpasa": ("Antalya", "Muratpaşa"), "konyaalti": ("Antalya", "Konyaaltı"), "kepez": ("Antalya", "Kepez"),
    "alanya": ("Antalya", "Alanya"), "manavgat": ("Antalya", "Manavgat"), "kas": ("Antalya", "Kaş"),
    "kemer": ("Antalya", "Kemer"), "serik": ("Antalya", "Serik"), "kumluca": ("Antalya", "Kumluca"),
    "finike": ("Antalya", "Finike"), "gazipasa": ("Antalya", "Gazipaşa"),
    # Adana
    "seyhan": ("Adana", "Seyhan"), "cukurova": ("Adana", "Çukurova"), "yuregir": ("Adana", "Yüreğir"),
    "saricam": ("Adana", "Sarıçam"), "ceyhan": ("Adana", "Ceyhan"), "kozan": ("Adana", "Kozan"),
    # Konya
    "selcuklu": ("Konya", "Selçuklu"), "meram": ("Konya", "Meram"), "karatay": ("Konya", "Karatay"),
    "eregli": ("Konya", "Ereğli"), "aksehir": ("Konya", "Akşehir"), "beysehir": ("Konya", "Beyşehir"),
    # Gaziantep
    "sahinbey": ("Gaziantep", "Şahinbey"), "sehitkamil": ("Gaziantep", "Şehitkamil"), "nizip": ("Gaziantep", "Nizip"),
    "islahiye": ("Gaziantep", "İslahiye"),
    # Şanlıurfa
    "haliliye": ("Şanlıurfa", "Haliliye"), "eyyubiye": ("Şanlıurfa", "Eyyübiye"), "karakopru": ("Şanlıurfa", "Karaköprü"),
    "siverek": ("Şanlıurfa", "Siverek"), "viransehir": ("Şanlıurfa", "Viranşehir"), "birecik": ("Şanlıurfa", "Birecik"),
    "suruc": ("Şanlıurfa", "Suruç"), "ceylanpinar": ("Şanlıurfa", "Ceylanpınar"),
    # Muğla
    "bodrum": ("Muğla", "Bodrum"), "fethiye": ("Muğla", "Fethiye"), "marmaris": ("Muğla", "Marmaris"),
    "mentese": ("Muğla", "Menteşe"), "milas": ("Muğla", "Milas"), "datca": ("Muğla", "Datça"),
    # Aydın
    "efeler": ("Aydın", "Efeler"), "kusadasi": ("Aydın", "Kuşadası"), "didim": ("Aydın", "Didim"),
    "soke": ("Aydın", "Söke"), "nazilli": ("Aydın", "Nazilli"),
    # Kocaeli
    "izmit": ("Kocaeli", "İzmit"), "gebze": ("Kocaeli", "Gebze"), "darica": ("Kocaeli", "Darıca"),
    "korfez": ("Kocaeli", "Körfez"), "golcuk": ("Kocaeli", "Gölcük"),
    # Tekirdağ
    "suleymanpasa": ("Tekirdağ", "Süleymanpaşa"), "corlu": ("Tekirdağ", "Çorlu"), "cerkezkoy": ("Tekirdağ", "Çerkezköy"),
    # Balıkesir
    "bandirma": ("Balıkesir", "Bandırma"), "edremit": ("Balıkesir", "Edremit"), "ayvalik": ("Balıkesir", "Ayvalık"),
    # Mersin
    "tarsus": ("Mersin", "Tarsus"), "anamur": ("Mersin", "Anamur"), "silifke": ("Mersin", "Silifke"),
    # Hatay
    "iskenderun": ("Hatay", "İskenderun"), "antakya": ("Hatay", "Antakya"), "dortyol": ("Hatay", "Dörtyol"),
    # Diyarbakır
    "baglar": ("Diyarbakır", "Bağlar"), "kayapinar": ("Diyarbakır", "Kayapınar"), "sur": ("Diyarbakır", "Sur"),
    "ergani": ("Diyarbakır", "Ergani"), "bismil": ("Diyarbakır", "Bismil"),
    # Trabzon
    "ortahisar": ("Trabzon", "Ortahisar"), "akcaabat": ("Trabzon", "Akçaabat"), "yomra": ("Trabzon", "Yomra"),
    # Samsun
    "ilkadim": ("Samsun", "İlkadım"), "atakum": ("Samsun", "Atakum"), "bafra": ("Samsun", "Bafra"), "carsamba": ("Samsun", "Çarşamba"),
    # Manisa
    "yunusemre": ("Manisa", "Yunusemre"), "akhisar": ("Manisa", "Akhisar"), "turgutlu": ("Manisa", "Turgutlu"), "salihli": ("Manisa", "Salihli"),
    # Mardin
    "artuklu": ("Mardin", "Artuklu"), "kiziltepe": ("Mardin", "Kızıltepe"), "midyat": ("Mardin", "Midyat"), "nusaybin": ("Mardin", "Nusaybin"),
    # Şırnak & Hakkari
    "cizre": ("Şırnak", "Cizre"), "silopi": ("Şırnak", "Silopi"), "yuksekova": ("Hakkari", "Yüksekova"),
    # Kahramanmaraş
    "elbistan": ("Kahramanmaraş", "Elbistan"), "afsin": ("Kahramanmaraş", "Afşin"),
    # Rize, Giresun, Ordu
    "cayeli": ("Rize", "Çayeli"), "bulancak": ("Giresun", "Bulancak"), "unye": ("Ordu", "Ünye"), "fatsa": ("Ordu", "Fatsa")
}

_TR_NORM_MAP = str.maketrans({
    "ç": "c", "Ç": "c", "ğ": "g", "Ğ": "g", "ı": "i", "I": "i", "İ": "i",
    "ö": "o", "Ö": "o", "ş": "s", "Ş": "s", "ü": "u", "Ü": "u", "â": "a", "Â": "a"
})

_AMBIGUOUS_PROVINCES = {"van", "mus", "ordu", "rize", "bolu", "kars", "siirt", "usak", "agri", "aydin", "bartin"}
_AMBIGUOUS_DISTRICTS = {
    "sur", "tut", "kas", "kumlu", "kartal", "fatih", "korfez", "cesme",
    "kemer", "of", "bor", "kale", "bulanik", "ovacik", "cinar", "saray", "yazihan", "mut"
}


def detect_location_from_text(
    text: str, 
    hashtags: Optional[List[str]] = None,
    author_name: str = "",
    screen_name: str = ""
) -> Tuple[str, str]:
    """
    Tweet metninden, hashtag'lerden ve yazar/kanal profilinden 81 il ve ilçe (city, district) bilgisini tespit eder.
    1. Hashtag'lerde ilçe ve il kontrolü
    2. Metin içinde ilçe tespiti (Örn: "Kahta'da trafik kazası", "Alanya'da yangın")
    3. Metin içinde 81 il tespiti (Örn: "Adıyaman'da kuvvetli yağış")
    4. Yazar adı / handle tespiti (Örn: @kahtaguncel, Kahta Belediyesi, Adıyaman Haber)
    """
    hashtags_list = hashtags or []
    norm_hashtags = {h.translate(_TR_NORM_MAP).lower() for h in hashtags_list if h}

    # 1. KADEME: Hashtag Kontrolü (İlçe ve İl)
    for d_key, (c_name, d_name) in TURKISH_DISTRICT_MAP.items():
        if d_key in norm_hashtags:
            return c_name, d_name

    for city in TURKISH_PROVINCES:
        city_norm = city.translate(_TR_NORM_MAP).lower()
        if city_norm in norm_hashtags:
            return city, "Merkez"

    # 2. KADEME: Metin İçi İlçe Tespiti (Öncelikli)
    norm_text = (text or "").translate(_TR_NORM_MAP).lower()
    for d_key, (c_name, d_name) in TURKISH_DISTRICT_MAP.items():
        if d_key in _AMBIGUOUS_DISTRICTS:
            pattern = rf"\b{re.escape(d_key)}(?:'(?:da|de|ta|te|ya|ye|a|e|nin|nun|in|un)\b|\s+(?:ilcesi|kaymakamligi|belediyesi)\b)"
        else:
            pattern = rf"\b{re.escape(d_key)}(?:'[a-z]+|\b)"
        if re.search(pattern, norm_text):
            return c_name, d_name

    # 3. KADEME: Metin İçi İl Tespiti
    for city in TURKISH_PROVINCES:
        city_norm = city.translate(_TR_NORM_MAP).lower()
        if city_norm in _AMBIGUOUS_PROVINCES:
            pattern = rf"\b{re.escape(city_norm)}(?:'(?:da|de|ta|te|dan|den|a|e|nin|nun|in|un)\b|\s+(?:valiligi|belediyesi|emniyet|jandarma|ili|ilinde)\b)"
            if re.search(pattern, norm_text):
                return city, "Merkez"
        else:
            pattern = rf"\b{re.escape(city_norm)}(?:'[a-z]+|\b)"
            if re.search(pattern, norm_text):
                return city, "Merkez"

    # 4. KADEME: Yazar Bilgisi / Hesap Adı Kontrolü (@kahtahaber, Adıyaman Valiliği vb.)
    combined_author = f"{author_name} {screen_name}".translate(_TR_NORM_MAP).lower()
    if combined_author.strip():
        for d_key, (c_name, d_name) in TURKISH_DISTRICT_MAP.items():
            if re.search(rf"\b{re.escape(d_key)}\b", combined_author):
                return c_name, d_name
        for city in TURKISH_PROVINCES:
            city_norm = city.translate(_TR_NORM_MAP).lower()
            if city_norm in _AMBIGUOUS_PROVINCES:
                pattern = rf"\b{re.escape(city_norm)}(?:valiligi|belediyesi|ajans|haber)\b"
                if re.search(pattern, combined_author):
                    return city, "Merkez"
            else:
                if re.search(rf"\b{re.escape(city_norm)}\b", combined_author):
                    return city, "Merkez"

    return "", ""


def extract_full_news_data(
    raw_tweet_item: Dict[str, Any], 
    list_config: Any, 
    retention_days: int = 2
) -> Optional[Dict[str, Any]]:
    """
    X API'den yakalanan bir tweet objesinden tüm haber, görsel, video, kart,
    alıntı tweet ve yazar verilerini çıkarır.
    """
    # Tweet nesnesini çöz
    content = raw_tweet_item.get("content", {}).get("itemContent", {}).get("tweet_results", {}).get("result", {})
    if not content:
        return None

    if content.get("__typename") == "TweetWithVisibilityResults":
        tweet = content.get("tweet", {})
    else:
        tweet = content

    tweet_id = tweet.get("rest_id")
    if not tweet_id:
        return None

    legacy = tweet.get("legacy", {})
    full_text = legacy.get("full_text", "")

    # Tarih çözümleme
    created_at_raw = legacy.get("created_at", "")
    created_dt, iso_str, epoch_ts = parse_twitter_date(created_at_raw)
    
    # Sisteme alınma zamanı
    now_dt = datetime.now(timezone.utc)
    
    # 2 Günlük TTL hesaplama (Haber çekildikten itibaren tam retention_days (2 gün) kalır)
    expire_dt = now_dt + timedelta(days=retention_days)
    expire_iso = expire_dt.isoformat()
    expire_ts = int(expire_dt.timestamp())

    # Medya Listeleri
    media_list = legacy.get("extended_entities", {}).get("media", [])
    if not media_list:
        media_list = legacy.get("entities", {}).get("media", [])

    images, videos, rich_media = extract_media_from_media_list(media_list)

    # Tweet Kartı (Haber linki önizlemesi)
    card_info = extract_card_info(tweet.get("card", {}))
    # Eğer doğrudan resim yoksa ama haber kartı resmi varsa görsellere ekle
    if not images and card_info.get("image_url"):
        images.append(card_info["image_url"])
        rich_media.append({
            "type": "card_image",
            "url": card_info["image_url"],
            "title": card_info.get("title"),
            "domain": card_info.get("domain")
        })

    # Alıntı Tweet (Quoted Tweet) Medyaları ve Bilgisi
    quoted_data = None
    quoted_result = tweet.get("quoted_status_result", {}).get("result", {})
    if quoted_result:
        q_tweet = quoted_result.get("tweet", {}) if quoted_result.get("__typename") == "TweetWithVisibilityResults" else quoted_result
        q_legacy = q_tweet.get("legacy", {})
        q_media_list = q_legacy.get("extended_entities", {}).get("media", []) or q_legacy.get("entities", {}).get("media", [])
        q_images, q_videos, q_rich_media = extract_media_from_media_list(q_media_list)
        
        # Alıntıdaki medyaları da ana listelere dahil et (böylece hiçbir video/resim kaçmaz)
        for q_img in q_images:
            if q_img not in images:
                images.append(q_img)
        for q_vid in q_videos:
            if q_vid not in videos:
                videos.append(q_vid)

        quoted_author = extract_author_details(q_tweet)
        quoted_data = {
            "tweet_id": q_tweet.get("rest_id"),
            "text": q_legacy.get("full_text", ""),
            "images": q_images,
            "videos": q_videos,
            "author": quoted_author
        }

    # URL ve Hashtag Çözümleme
    entities = legacy.get("entities", {})
    urls_data = entities.get("urls", [])
    external_links = []
    article_url = None

    for u in urls_data:
        exp_url = u.get("expanded_url")
        if exp_url:
            external_links.append(exp_url)
            # Eğer twitter içi durum linki değilse bu bir dış haber bağlantısıdır
            if not article_url and "twitter.com" not in exp_url and "x.com" not in exp_url:
                article_url = exp_url

    hashtags = [h.get("text") for h in entities.get("hashtags", []) if h.get("text")]

    # Temiz metin: t.co linklerini çıkarılmış veya okunabilir hali
    clean_text = full_text
    # Tweet sonundaki t.co medya linklerini temizle
    clean_text = re.sub(r'https://t\.co/\w+\s*$', '', clean_text).strip()

    # Yazar Bilgisi
    author_info = extract_author_details(tweet)
    author_username = author_info.get("username", "")

    # Gerçek Tweet URL'si
    source_url = f"https://x.com/{author_username}/status/{tweet_id}" if author_username else f"https://x.com/i/web/status/{tweet_id}"

    # Etkileşim Metrikleri
    metrics = {
        "likes": legacy.get("favorite_count", 0),
        "retweets": legacy.get("retweet_count", 0),
        "replies": legacy.get("reply_count", 0),
        "quotes": legacy.get("quote_count", 0),
        "views": tweet.get("views", {}).get("count")
    }

    # Kategori Belirleme
    category_slug = getattr(list_config, "category", "") or "gundem"
    category_name = getattr(list_config, "name", "") or "Gündem"
    list_id = getattr(list_config, "list_id", "")
    list_url = getattr(list_config, "url", f"https://x.com/i/lists/{list_id}")

    # Otonom Montaj (AutoPilot) & Çapraz Platform (Web + Android) Standart Alanları
    effective_text = clean_text or full_text or ""
    primary_image_url = images[0] if images else ""
    primary_video_url = videos[0] if videos else ""
    primary_media_url = primary_video_url or primary_image_url
    primary_media_type = "VIDEO" if primary_video_url else ("IMAGE" if primary_image_url else "NONE")
    author_display = author_info.get("name") or author_info.get("username") or "X (Twitter)"
    detected_city, detected_district = detect_location_from_text(effective_text, hashtags, author_display, author_username)

    # Eksiksiz Firestore Dokümanı
    doc_payload = {
        "tweet_id": tweet_id,
        "text": full_text,
        "clean_text": clean_text,
        "images": images,
        "videos": videos,
        "has_media": bool(images or videos),
        "media_count": len(images) + len(videos),
        "rich_media": rich_media,
        "card": card_info if card_info.get("has_card") else None,
        "quoted_tweet": quoted_data,
        "external_links": external_links,
        "article_url": article_url or card_info.get("url"),
        "hashtags": hashtags,
        "metrics": metrics,
        "source_url": source_url,
        "author": author_info,
        
        # Liste ve Kategori Bilgileri
        "category": category_slug,
        "category_name": category_name,
        "list_name": category_name,
        "list_id": list_id,
        "list_url": list_url,

        # Otonom Montaj (AutoPilot) & Çapraz Platform (Web + Android) Standart Alanları
        "is_auto_montaged": False,
        "title": (effective_text[:90] + "...") if len(effective_text) > 90 else effective_text,
        "description": effective_text,
        "mediaUrl": primary_media_url,
        "imageUrl": primary_image_url,
        "videoUrl": primary_video_url,
        "mediaType": primary_media_type,
        "sourceName": author_display,
        "source": author_display,
        "sourceUrl": source_url,
        "city": detected_city,
        "district": detected_district,
        "il": detected_city,
        "ilce": detected_district,

        # Tarihler & TTL (2 Günlük Silme için)
        "created_at": created_at_raw,
        "published_at": iso_str,
        "published_timestamp": epoch_ts,
        "ingested_at": now_dt.isoformat(),
        "ingested_timestamp": int(now_dt.timestamp()),
        "expires_at": expire_iso,
        "expires_timestamp": expire_ts,
        "retention_days": retention_days
    }

    return doc_payload
