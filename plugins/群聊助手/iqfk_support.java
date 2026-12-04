// iqfk_support.java — 群聊助手内置 apix.iqfk.top 表情；供本插件与独立 emoji 插件 loadJava 共用；群聊入口含 20s 限流
import java.util.HashMap;
import java.util.LinkedHashMap;

// ---- apix.iqfk.top（默认值；运行时用 getIqfkApiKey()）----
String API_KEY_IQFK = DEF_IQFK_API_KEY;

/** 有界去重：最多保留最近 N 条 msgId，避免长期内存增长 */
int JHBQ_PROCESSED_MAX = 500;
LinkedHashMap jhbqProcessedMsgIds = new LinkedHashMap();

HashMap<String, String> memeMap = new HashMap<>();

boolean jhbqHasProcessed(long msgId) {
    return jhbqProcessedMsgIds.containsKey(Long.valueOf(msgId));
}

void jhbqMarkProcessed(long msgId) {
    Long key = Long.valueOf(msgId);
    jhbqProcessedMsgIds.remove(key);
    jhbqProcessedMsgIds.put(key, Long.valueOf(System.currentTimeMillis()));
    while (jhbqProcessedMsgIds.size() > JHBQ_PROCESSED_MAX) {
        Object first = jhbqProcessedMsgIds.keySet().iterator().next();
        jhbqProcessedMsgIds.remove(first);
    }
}

void jhbqUnmarkProcessed(long msgId) {
    jhbqProcessedMsgIds.remove(Long.valueOf(msgId));
}

// 防抖：同一关键词在 1 秒内不重复发送
HashMap<String, Long> lastSendTime = new HashMap<>();

// SV2 关键词集合（与 registerSv2 同步，供 isSv2Keyword / needsDualAvatar 判断走 sv2 接口）
HashSet<String> sv2Keywords = new HashSet<>();

/** 引用标题为此值时，仅列出可用关键词菜单（不触发表情生成） */
String EMOJI_MENU_TRIGGER = "/表情菜单";

/** 单条文本上限（略防超长） */
int EMOJI_MENU_CHUNK = 1800;

// 群聊助手：非自己 + 命中 memeMap 关键词时 20 秒全局 1 次；自己 isSend 不限且不消耗槽；菜单不占槽
long GC_IQFK_RATE_MS = 20000L;
long iqfkGroupLastEmojiMs = 0L;
Object iqfkGroupRateLock = new Object();

String iqfkJoinKeywords(java.util.ArrayList<String> keys) {
    if (keys == null || keys.isEmpty()) return "";
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < keys.size(); i++) {
        if (i > 0) b.append("、");
        b.append(keys.get(i));
    }
    return b.toString();
}

/** 关键词 Unicode 字符数（中文按 1 字计） */
int iqfkKeywordCharLen(String s) {
    if (s == null || s.isEmpty()) return 0;
    return s.codePointCount(0, s.length());
}

/** 按字数升序，同字数字典序 */
void iqfkSortKeywordsByCharLen(java.util.ArrayList<String> keys) {
    if (keys == null || keys.size() <= 1) return;
    java.util.Collections.sort(keys, new java.util.Comparator<String>() {
        public int compare(String a, String b) {
            int la = iqfkKeywordCharLen(a);
            int lb = iqfkKeywordCharLen(b);
            if (la != lb) return la - lb;
            return a.compareTo(b);
        }
    });
}

/** 超长时按长度粗切分条（极少触发） */
void iqfkSendTextChunkedSimple(String talker, String text) {
    if (text == null || text.length() == 0) return;
    int p = 0;
    int n = text.length();
    boolean first = true;
    while (p < n) {
        int end = Math.min(p + EMOJI_MENU_CHUNK, n);
        String part = text.substring(p, end);
        if (!first) {
            part = "（续）\n" + part;
        }
        sendText(talker, part);
        first = false;
        p = end;
    }
}

/**
 * /表情菜单：单人 / 双人分区，各按字数有序（不标 1字 2字）。
 */
void sendEmojiKeywordMenu(String talker) {
    try {
        java.util.ArrayList<String> sv1 = new java.util.ArrayList();
        java.util.ArrayList<String> sv2 = new java.util.ArrayList();
        for (Object ko : memeMap.keySet()) {
            String k = (String) ko;
            if (sv2Keywords.contains(k)) {
                sv2.add(k);
            } else {
                sv1.add(k);
            }
        }
        iqfkSortKeywordsByCharLen(sv1);
        iqfkSortKeywordsByCharLen(sv2);
        StringBuilder sb = new StringBuilder();
        sb.append("引用口令菜单：\n单人：\n");
        sb.append(iqfkJoinKeywords(sv1));
        sb.append("\n双人：\n");
        sb.append(iqfkJoinKeywords(sv2));
        String full = sb.toString();
        if (full.length() <= EMOJI_MENU_CHUNK) {
            sendText(talker, full);
        } else {
            iqfkSendTextChunkedSimple(talker, full);
        }
        log("[表情菜单] t=" + System.currentTimeMillis() + " line=sendEmojiKeywordMenu talker=" + talker + " sv1=" + sv1.size() + " sv2=" + sv2.size());
    } catch (Throwable e) {
        log("[表情菜单] t=" + System.currentTimeMillis() + " line=sendEmojiKeywordMenu err=" + e);
    }
}

/** SV1：GET apix.iqfk.top/api/sv1（buildSv1ApiUrl），主参数 url；部分关键词双人头像见 needsDualAvatar */
void registerSv1(String keyword, String memeId) { memeMap.put(keyword, memeId); }

/** SV2：GET apix.iqfk.top/api/sv2（buildSv2ApiUrl + Authorization），url1=发送者、url2=被引用者，全部为双人逻辑 */
void registerSv2(String keyword, String memeId) { memeMap.put(keyword, memeId); sv2Keywords.add(keyword); }

void iqfkSupportOnLoad() {
    try {
        API_KEY_IQFK = getIqfkApiKey();
    } catch (Throwable e) {
        API_KEY_IQFK = DEF_IQFK_API_KEY;
    }
    memeMap.clear();
    sv2Keywords.clear();
    jhbqProcessedMsgIds.clear();

    // ---------- SV1：apix.iqfk.top/api/sv1 ----------
    registerSv1("吃", "eat");
    registerSv1("拍", "pat");
    registerSv1("捣", "pound");
    registerSv1("拜", "worship");
    registerSv1("贴贴", "tightly");
    registerSv1("摸", "petpet");
    registerSv1("转", "turn");
    registerSv1("反了", "upside_down");
    registerSv1("木鱼", "wooden_fish");
    registerSv1("撕开", "rip_clothes");
    registerSv1("捶爆", "thump_wildly");
    registerSv1("锤", "hammer");
    registerSv1("抛", "throw_gif");
    registerSv1("捏", "pinch");
    registerSv1("吸", "suck");
    registerSv1("跳舞", "stickman_dancing");
    registerSv1("踩", "step_on");
    registerSv1("蜘蛛", "spider");
    registerSv1("挠头", "scratch_head");
    registerSv1("开导", "masturbate");
    registerSv1("追火车", "chase_train");
    registerSv1("揍你", "chuini");
    registerSv1("踢你", "kick_ball");
    registerSv1("抱你", "hold_tight");
    registerSv1("蹭你", "capoo_rub");
    registerSv1("怎么说话", "beat_head");
    registerSv1("避雷", "family_know");
    registerSv1("都是你", "fill_head");
    registerSv1("out", "out");
    registerSv1("猫猫抓", "cat_scratch");
    registerSv1("转圈", "sphere_rotate");
    registerSv1("让我进去", "let_me_in");
    registerSv1("三维旋转", "rotate_3d");
    registerSv1("灰飞烟灭", "fade_away");
    registerSv1("不要靠近", "dont_go_near");
    registerSv1("急急国王", "jiji_king");
    registerSv1("这像画吗", "paint");
    registerSv1("你不懂啦", "dont_get");
    registerSv1("宝宝是我", "baby");
    registerSv1("指指点点", "zzdd");
    registerSv1("榴莲坤头", "ikun_durian_head");
    registerSv1("蜜雪冰城", "mixue");
    registerSv1("荣耀之丘", "kurogames_rover_cards");
    registerSv1("抽卡非酋", "kurogames_changli_finger");
    registerSv1("窃窃私语", "whisper");
    registerSv1("灰姑娘吃", "cinderella_eat");
    registerSv1("亚托莉指", "atri_finger");
    registerSv1("毒瘾发作", "addiction");
    registerSv1("飞廉之猩", "kurogames_orang");
    registerSv1("柴郡点赞", "azur_lane_cheshire_thumbs_up");
    registerSv1("我勒个豆", "peas");
    registerSv1("什么东西", "something");
    registerSv1("宁宁困惑", "yuzu_soft_ayachi_nene");
    registerSv1("夜兰手机", "mihoyo_yelan_phone");
    registerSv1("付费观看", "pay_to_watch");
    registerSv1("咖波砸蛋", "capoo_smash_egg");
    registerSv1("弗洛洛吃", "kurogames_phrolova_eat");
    registerSv1("漂泊者舔", "kurogames_rover_lick");
    registerSv1("燃起来了", "ignite");
    registerSv1("骑龙王", "qilongwang");
    registerSv1("今汐坐", "kurogames_jinhsi_sit");
    registerSv1("新年好", "happy_new_year");
    registerSv1("不要脸", "buyaolian");
    registerSv1("卖掉了", "sold_out");
    registerSv1("咖波打", "capooplay");
    registerSv1("露帕吃", "kurogames_lupa_eat");
    registerSv1("草神啃", "nahida_bite");
    registerSv1("金字塔", "pyramid");
    registerSv1("炖群友", "stew");
    registerSv1("玩游戏", "play_game");
    registerSv1("汤姆笑", "tom_tease");
    registerSv1("回旋转", "swirl_turn");
    registerSv1("科目三", "subject3");
    registerSv1("体温枪", "thermometer_gun");
    registerSv1("鸡符咒", "this_chicken");
    registerSv1("洗衣机", "washer");
    registerSv1("风车转", "windmill_turn");
    registerSv1("你不懂", "you_dont_get");
    registerSv1("抱大腿", "hug_leg");
    registerSv1("哈哈镜", "funny_mirror");
    registerSv1("棒棒糖", "lick_candy");
    registerSv1("冰红茶", "ice_tea_head");
    registerSv1("可莉吃", "klee_eat");
    registerSv1("字符画", "charpic");
    registerSv1("盯着你", "stare_at_you");
    registerSv1("像素化", "pixelate");
    registerSv1("打棒球", "play_baseball");
    registerSv1("坐得住", "sit_still");
    registerSv1("大傻椿", "kurogames_camellya_photo");
    registerSv1("小黑子", "ikun_head");
    registerSv1("卖身契", "contract");
    registerSv1("火柴鹿", "huochailu");
    registerSv1("垃圾桶", "garbage");
    registerSv1("尤诺抱", "kurogames_iuno_hug");
    registerSv1("看情书", "read_love_letters");
    registerSv1("疾风鹿", "chillet_deer");
    registerSv1("七七舔", "mihoyo_qiqi_suck");
    registerSv1("今汐吃", "kurogames_jinhsi_eat");
    registerSv1("验孕棒", "pregnancy_test");
    registerSv1("未亡人", "widow");
    registerSv1("兑换券", "coupon");
    registerSv1("后空翻", "backflip");
    registerSv1("打篮球", "play_basketball");
    registerSv1("听音乐", "listen_music");
    registerSv1("无响应", "no_response");
    registerSv1("笨死了", "myplay");
    registerSv1("爆炒你", "caosini");
    registerSv1("电死你", "electrify_you");
    registerSv1("付款码", "payment_code");
    registerSv1("敬礼喵", "yesirmiao");
    registerSv1("追杀你", "zhuishamiao");
    registerSv1("斯科特", "sikete");
    registerSv1("叠罗汉", "dieluohan");
    registerSv1("你再说", "nizaishuo");
    registerSv1("橘子头", "orange_head");
    registerSv1("看烟花", "fireworks_head");
    registerSv1("睡梦中", "miss_in_my_sleep");
    registerSv1("露帕指", "kurogames_lupa_photo");
    registerSv1("伍六七", "scissor_seven_head");
    registerSv1("折枝画", "kurogames_zhezhi_draw");
    registerSv1("阿布哭", "kurogames_abby_weeping");
    registerSv1("看看腿", "look_leg");
    registerSv1("咖波掏", "capoo_fished_out");
    registerSv1("Ciallo", "yuzu_soft_ciallo");
    registerSv1("doro鸭", "doroya");
    registerSv1("doro点赞", "doro");
    registerSv1("doro爱", "doro_dear");
    registerSv1("doro舔", "doro_lick");
    registerSv1("doro外卖", "dorowaimai");
    registerSv1("扔石", "throwing_poop");
    registerSv1("钓鱼", "fishing");
    registerSv1("符咒", "rune");
    registerSv1("放屁", "fart");
    registerSv1("在想", "think_what");
    registerSv1("致电", "you_should_call");
    registerSv1("红温", "flush");
    registerSv1("弹你", "flick");
    registerSv1("闪瞎", "flash_blind");
    registerSv1("嘲笑", "taunt");
    registerSv1("抓走", "time_to_go");
    registerSv1("上香", "mourning");
    registerSv1("加载", "loading");
    registerSv1("关注", "follow");
    registerSv1("怒撕", "rip_angrily");
    registerSv1("鼓掌", "applaud");
    registerSv1("震惊", "shock");
    registerSv1("收养", "adoption");
    registerSv1("挚爱", "anyliew_people_i_like");
    registerSv1("挣扎", "anyliew_struggling");
    registerSv1("求我", "begged_me");
    registerSv1("洗了", "xile");
    registerSv1("奶龙", "pinailong");
    registerSv1("小强", "cockroaches");
    registerSv1("迷你", "dinosaur_head");
    registerSv1("怼地", "duidi");
    registerSv1("发烧", "fever");
    registerSv1("篮球", "ikun_basketball");
    registerSv1("原批", "mihoyo_genshin_impact_players");
    registerSv1("需要", "need");
    registerSv1("别碰", "dont_touch");
    registerSv1("艾特", "why_at_me");
    registerSv1("支柱", "support");
    registerSv1("小丑", "clown_mask");
    registerSv1("鄙视", "mahiro_fuck");
    registerSv1("晚安", "kurogames_good_night");
    registerSv1("滑稽", "clownish");
    registerSv1("小手", "small_hands");
    registerSv1("一样", "alike");
    registerSv1("添乱", "add_chaos");
    registerSv1("群青", "cyan");
    registerSv1("墙纸", "wallpaper");
    registerSv1("震动", "vibrate");
    registerSv1("无语", "speechless");
    registerSv1("砸碎", "smash");
    registerSv1("看书", "read_book");
    registerSv1("晃脑", "shake_head");
    registerSv1("打拳", "punch");
    registerSv1("土豆", "potato");
    registerSv1("鸣批", "kurogames_mp");
    registerSv1("催眠", "saimin_app");
    registerSv1("诈尸", "rise_dead");
    registerSv1("快逃", "run_away");
    registerSv1("丢猫", "diucat");
    registerSv1("喷射", "penshe");
    registerSv1("嘴你", "zuini");
    registerSv1("嘿壳", "heike");
    registerSv1("日出", "richu");
    registerSv1("列队", "liedui");
    registerSv1("榴莲", "durian");
    registerSv1("下班", "downban");
    registerSv1("坤坤", "ikun_need_tv");
    registerSv1("龙手", "dragon_hand");
    registerSv1("死刑", "mihoyo_funina_death_penalty");
    registerSv1("人机", "mihoyo_ineffa_droid");
    registerSv1("忠诚", "zhogncheng");
    registerSv1("摸鱼", "slacking_off");
    registerSv1("骑马", "horse_riding");
    registerSv1("躺撅", "laydown_do");
    registerSv1("坐撅", "sitdown_do");
    registerSv1("甩", "shuai");
    registerSv1("爬", "crawl");
    registerSv1("顶", "play");
    registerSv1("敲", "knock");
    registerSv1("捶", "thump");
    registerSv1("扔", "throw");
    registerSv1("撕", "rip");
    registerSv1("炖", "capoo_stew");
    registerSv1("盯", "jerry_stare");
    registerSv1("滚", "roll");
    registerSv1("撞", "capoo_strike");
    registerSv1("舔", "shiroko_pero");
    registerSv1("跳", "jump");
    registerSv1("ok", "ok");
    registerSv1("肥仔网络皇帝", "feizhaiking");
    registerSv1("职业选手", "zhiyexuanshou");
    registerSv1("你是二次元", "erciyuan");

    // ---------- SV2：apix.iqfk.top/api/sv2（双人 url1/url2 + Bearer）----------
    registerSv2("小掘", "little_do");
    registerSv2("超市", "do");
    registerSv2("看看你的", "can_can_need");
    registerSv2("口", "oral_sex");
    registerSv2("鞭打", "lash");
    registerSv2("击剑", "fencing");
    registerSv2("抱抱", "hug");
    registerSv2("揍", "beat_up");
    registerSv2("贴", "rub");
    registerSv2("猪猪车", "pigcar");
    registerSv2("锤你", "dorochui");
    registerSv2("吉伊卡哇", "chiikawa");
    registerSv2("骑你", "qi");
    gcaLog("iqfk", "onLoad", 408, "已加载 " + memeMap.size() + " 个表情 (SV1: " + (memeMap.size() - sv2Keywords.size()) + " + SV2: " + sv2Keywords.size() + ")；菜单触发=" + EMOJI_MENU_TRIGGER);
}

void iqfkSupportOnUnload() {
    jhbqProcessedMsgIds.clear();
    lastSendTime.clear();
    memeMap.clear();
    sv2Keywords.clear();
    synchronized (iqfkGroupRateLock) {
        iqfkGroupLastEmojiMs = 0L;
    }
    gcaLog("iqfk", "onUnload", 419, "已卸载");
}

/** 判断是否为双人头像关键词（SV1双人 + SV2全部） */
boolean needsDualAvatar(String keyword) {
    if (keyword == null) return false;
    String k = keyword.trim();
    // SV1 双人关键词
    if (k.equals("艹你") || k.equals("揍你") || k.equals("踢你") || k.equals("抱你") || k.equals("蹭你")) return true;
    // SV2 全部关键词都需要双人头像
    if (sv2Keywords.contains(k)) return true;
    return false;
}

/** 判断是否为 SV2 关键词 */
boolean isSv2Keyword(String keyword) {
    return keyword != null && sv2Keywords.contains(keyword.trim());
}

/**
 * 构建 SV2 API URL（支持双人头像：url1=发送者, url2=被引用者）
 */
String buildSv2ApiUrl(String meme, String url1Raw, String url2Raw) {
    try {
        String encMeme = java.net.URLEncoder.encode(meme, "UTF-8");
        String encUrl1 = java.net.URLEncoder.encode(url1Raw != null ? url1Raw : "", "UTF-8");
        String encUrl2 = java.net.URLEncoder.encode(url2Raw != null ? url2Raw : "", "UTF-8");
        return "https://apix.iqfk.top/api/sv2?meme=" + encMeme
                + "&url1=" + encUrl1
                + "&url2=" + encUrl2;
    } catch (Exception e) {
        log("[SV2 URL] 构建失败: " + e);
        return null;
    }
}

/**
 * 构建 SV1 API URL（单人头像）
 */
String buildSv1ApiUrl(String meme, String urlRaw) {
    try {
        String encMeme = java.net.URLEncoder.encode(meme, "UTF-8");
        String encUrl = java.net.URLEncoder.encode(urlRaw != null ? urlRaw : "", "UTF-8");
        String encKey = java.net.URLEncoder.encode(getIqfkApiKey(), "UTF-8");
        return "https://apix.iqfk.top/api/sv1?meme=" + encMeme
                + "&url=" + encUrl
                + "&key=" + encKey;
    } catch (Exception e) {
        log("[SV1 URL] 构建失败: " + e);
        return null;
    }
}

/**
 * 缩小图片（最大宽度 800px）并转为 JPEG，返回临时文件路径
 */
String prepareImageForSend(String srcPath) {
    try {
        var opts = new android.graphics.BitmapFactory.Options();
        opts.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
        var bitmap = android.graphics.BitmapFactory.decodeFile(srcPath, opts);
        if (bitmap == null) {
            log("[图片处理] 解码失败");
            return null;
        }

        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int maxWidth = 800;
        if (w > maxWidth) {
            float ratio = (float) maxWidth / w;
            int newH = Math.round(h * ratio);
            var scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, maxWidth, newH, true);
            bitmap.recycle();
            bitmap = scaled;
            w = maxWidth;
            h = newH;
        }

        String outPath = srcPath + "_send.jpg";
        java.io.FileOutputStream fos = new java.io.FileOutputStream(outPath);
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, fos);
        fos.close();
        bitmap.recycle();
        log("[图片处理] 生成发送文件: " + outPath + " (" + w + "x" + h + ")");
        return outPath;
    } catch (Exception e) {
        log("[图片处理] 失败: " + e);
        return null;
    }
}

/**
 * 下载完成后根据文件头判断类型（不依赖 URL 后缀或 Content-Type）。
 * 1=GIF（GIF87a/GIF89a）；2=PNG；3=JPEG；4=WebP；0=未识别（仍按栅格图尝试解码）。
 */
int sniffDownloadedImageKind(java.io.File file) {
    java.io.FileInputStream fis = null;
    try {
        fis = new java.io.FileInputStream(file);
        byte[] b = new byte[12];
        int r = fis.read(b);
        if (r < 3) return 0;
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return 1;
        if (r >= 8 && b[0] == (byte) 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return 2;
        if (r >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return 3;
        if (r >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'I' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return 4;
    } catch (Throwable e) {
        log("[下载] sniffDownloadedImageKind err=" + e);
    } finally {
        if (fis != null) {
            try {
                fis.close();
            } catch (Throwable ignored) {}
        }
    }
    return 0;
}

/**
 * 通用图片处理 + 发送
 * @param useSv2 是否使用 SV2 接口
 * @param avatarUrl1 主头像（SV1 为被引用者头像；SV2 为发送者头像 → url1）
 * @param avatarUrl2 次头像（SV2 为被引用者头像 → url2；SV1 忽略）
 */
void processImage(String talker, String meme, String avatarUrl1, String avatarUrl2, long msgId, boolean useSv2) {
    String apiUrl;
    if (useSv2) {
        apiUrl = buildSv2ApiUrl(meme, avatarUrl1, avatarUrl2);
    } else {
        apiUrl = buildSv1ApiUrl(meme, avatarUrl1);
    }

    if (apiUrl == null) {
        log("[API] URL 构建失败");
        jhbqUnmarkProcessed(msgId);
        return;
    }

    // SV2 请求需要 Header 传 Key
    java.util.Map<String, String> headers = null;
    if (useSv2) {
        headers = new java.util.HashMap<>();
        headers.put("Authorization", "Bearer " + getIqfkApiKey());
    }

    String cacheBase = cacheDir + "/jhbq_" + msgId;
    download(apiUrl, cacheBase + ".tmp", headers, file -> {
        if (file == null) {
            log("[下载] 失败");
            jhbqUnmarkProcessed(msgId);
            return;
        }
        log("合成表情文件下载成功");
        int kind = sniffDownloadedImageKind(file);
        if (kind == 1) {
            String gifPath = cacheBase + ".gif";
            if (!file.renameTo(new java.io.File(gifPath))) {
                log("[GIF] rename .tmp -> .gif 失败 msgId=" + msgId);
                jhbqUnmarkProcessed(msgId);
                return;
            }
            log("[GIF] 魔数识别 GIF，尝试 sendEmoji msgId=" + msgId);
            delay(0, () -> {
                try {
                    sendEmoji(talker, gifPath);
                    log("[GIF] sendEmoji 成功 msgId=" + msgId);
                } catch (Throwable e) {
                    log("[GIF] sendEmoji 失败 msgId=" + msgId + " err=" + e);
                }
                delay(5000, () -> {
                    try {
                        if (new java.io.File(gifPath).delete()) {
                            log("[GIF] 已清理临时文件 msgId=" + msgId);
                        }
                    } catch (Throwable ignored) {}
                });
            });
            return;
        }

        String ext = ".png";
        if (kind == 3) {
            ext = ".jpg";
        } else if (kind == 4) {
            ext = ".webp";
        } else if (kind == 0) {
            log("[栅格图] 未识别魔数，按 PNG 扩展名尝试解码 meme=" + meme + " msgId=" + msgId);
        }

        String rasterPath = cacheBase + ext;
        if (!file.renameTo(new java.io.File(rasterPath))) {
            log("[栅格图] rename .tmp 失败 msgId=" + msgId + " ext=" + ext);
            jhbqUnmarkProcessed(msgId);
            return;
        }
        log("[栅格图] kind=" + kind + " path=" + rasterPath + " msgId=" + msgId);

        String prepared = prepareImageForSend(rasterPath);
        if (prepared != null) {
            try {
                new java.io.File(rasterPath).delete();
            } catch (Throwable ignored) {}
            delay(0, () -> {
                try {
                    java.io.File f = new java.io.File(prepared);
                    if (f.exists() && f.length() > 0) {
                        sendImage(talker, prepared);
                        log("[栅格图] sendImage 成功 msgId=" + msgId);
                    } else {
                        log("[栅格图] 发送文件无效 msgId=" + msgId);
                    }
                } catch (Throwable e) {
                    log("[栅格图] sendImage 异常 msgId=" + msgId + " err=" + e);
                }
                delay(2000, () -> {
                    try {
                        new java.io.File(prepared).delete();
                    } catch (Throwable ignored2) {}
                });
            });
        } else {
            delay(0, () -> {
                try {
                    sendImage(talker, rasterPath);
                    log("[栅格图] 原图 sendImage 成功 msgId=" + msgId);
                } catch (Throwable e) {
                    log("[栅格图] 原图 sendImage 失败 msgId=" + msgId + " err=" + e);
                }
                delay(2000, () -> {
                    try {
                        new java.io.File(rasterPath).delete();
                    } catch (Throwable ignored2) {}
                });
            });
        }
    });
}

/**
 * groupChatMode=true：群聊助手，非自己且引用标题为 memeMap 关键词时 20s 限流；可处理他人引用。
 * groupChatMode=false：独立 emoji 插件，仅自己发送的引用（isSend）。
 */
void iqfkOnHandleMsgCore(Object msg, boolean groupChatMode) {
    if (msg == null) return;
    if (!msg.isQuote()) return;
    try {
        if (!groupChatMode && !msg.isSend()) return;

        String talker = msg.getTalker();
        if (talker == null || talker.isEmpty()) return;

        var quote = msg.getQuoteMsg();
        if (quote == null) return;
        String title = quote.getTitle();
        if (title == null) return;

        String keyword = title.trim();
        boolean isSelf = true;
        try {
            isSelf = msg.isSend();
        } catch (Throwable ignored) {}

        if (EMOJI_MENU_TRIGGER.equals(keyword)) {
            long menuMsgId = msg.getMsgId();
            if (jhbqHasProcessed(menuMsgId)) return;
            jhbqMarkProcessed(menuMsgId);
            sendEmojiKeywordMenu(talker);
            gcaLog("iqfk", "menu", 683, "引用标题=" + keyword + " groupMode=" + groupChatMode);
            return;
        }

        String meme = memeMap.get(keyword);
        if (meme == null) return;

        // 群聊：非自己且命中表情关键词时做 20s 限流（菜单、非关键词不占槽、不提示）
        if (groupChatMode && !isSelf) {
            long now = System.currentTimeMillis();
            long elapsed;
            synchronized (iqfkGroupRateLock) {
                elapsed = now - iqfkGroupLastEmojiMs;
            }
            if (elapsed < GC_IQFK_RATE_MS) {
                long remainSec = (GC_IQFK_RATE_MS - elapsed + 999L) / 1000L;
                try {
                    sendText(talker, "[表情合成] 过于频繁，稍后再试（约" + remainSec + "s）");
                } catch (Throwable rateSendE) {
                    log("[群聊助手][iqfk][rateSendErr] t=" + System.currentTimeMillis() + " err=" + rateSendE);
                }
                log("[群聊助手][iqfk][rate] t=" + now + " msgId=" + msg.getMsgId() + " keyword=" + keyword + " remainSec=" + remainSec);
                return;
            }
        }

        long msgId = msg.getMsgId();
        if (jhbqHasProcessed(msgId)) return;

        String key = talker + "_" + meme;
        Long last = lastSendTime.get(key);
        if (last != null && System.currentTimeMillis() - last < 1000) {
            gcaLog("iqfk", "debounce", 715, "跳过重复请求 meme=" + meme);
            return;
        }

        jhbqMarkProcessed(msgId);
        lastSendTime.put(key, System.currentTimeMillis());

        boolean useSv2 = isSv2Keyword(keyword);
        gcaLog("iqfk", "hit", 723, title + " → " + meme + (useSv2 ? " [SV2]" : " [SV1]") + " groupMode=" + groupChatMode);

        String senderWxid = msg.getSendTalker();
        String quoteWxid = quote.getSendTalker();
        String url1 = "";
        String url2 = "";

        if (useSv2) {
            try {
                url1 = getAvatarUrl(senderWxid, true);
                if (url1 == null) url1 = "";
            } catch (Throwable t) {}
            try {
                url2 = getAvatarUrl(quoteWxid, true);
                if (url2 == null) url2 = "";
            } catch (Throwable t) {}
            log("[SV2双人] 发送者=" + senderWxid + " → url1, 被引用者=" + quoteWxid + " → url2");
        } else {
            try {
                url1 = getAvatarUrl(quoteWxid, true);
                if (url1 == null) url1 = "";
            } catch (Throwable t) {}
            if (needsDualAvatar(keyword)) {
                try {
                    url2 = getAvatarUrl(senderWxid, true);
                    if (url2 == null) url2 = "";
                } catch (Throwable t) {}
                log("[SV1双人] 发送者=" + senderWxid + " 被引用者=" + quoteWxid);
            }
        }
        log("获取头像 url1:"+url1 +" url2:"+url2);
        // 发起 iqfk 下载前占群聊限流槽（非自己）；失败不回退，防连点
        if (groupChatMode && !isSelf) {
            synchronized (iqfkGroupRateLock) {
                iqfkGroupLastEmojiMs = System.currentTimeMillis();
            }
            log("[群聊助手][iqfk][slot] t=" + iqfkGroupLastEmojiMs + " msgId=" + msgId + " 已占限流槽");
        }

        processImage(talker, meme, url1, url2, msgId, useSv2);
    } catch (Throwable e) {
        log("[iqfk][core] 异常: " + e);
    }
}

/** 独立 emoji 插件：仅自己发送的引用，无群聊 20s 限流 */
void iqfkOnHandleMsg(Object msg) {
    iqfkOnHandleMsgCore(msg, false);
}

/** 群聊助手：含 20s 限流（非自己），自己不限 */
void iqfkOnHandleMsgGroupChat(Object msg) {
    iqfkOnHandleMsgCore(msg, true);
}