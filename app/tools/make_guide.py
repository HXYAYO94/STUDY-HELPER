#!/usr/bin/env python3
# 生成 Study Helper 安装/使用/排障 一图流
from PIL import Image, ImageDraw, ImageFont

FP = "/system/fonts/NotoSansCJK-Regular.ttc"
def F(s): return ImageFont.truetype(FP, s)
TITLE, SEC, ITEM, SUB, FOOT = F(50), F(38), F(31), F(26), F(24)
W = 1080
ACC, WHITE, GRAY, WARN, BLUE = (127, 209, 174), (245, 245, 245), (160, 160, 168), (226, 170, 96), (120, 170, 235)
PUNCT = "。，、；：」』）】"

canvas = Image.new("RGB", (W, 4200), (8, 8, 10))
d = ImageDraw.Draw(canvas)


def wrap(text, x, y, font, fill, maxw, step):
    cur = ""
    for ch in text:
        if d.textlength(cur + ch, font=font) > maxw and cur:
            if ch in PUNCT:
                d.text((x, y), cur + ch, font=font, fill=fill)
                y += step
                cur = ""
                continue
            d.text((x, y), cur, font=font, fill=fill)
            y += step
            cur = ch
        else:
            cur += ch
    if cur:
        d.text((x, y), cur, font=font, fill=fill)
        y += step
    return y


def divider(y):
    d.line((64, y, W - 64, y), fill=(42, 42, 50), width=2)
    return y + 42


def section(y, title, hint, color=ACC):
    d.text((64, y), title, font=SEC, fill=color)
    y += 56
    if hint:
        y = wrap(hint, 64, y, SUB, GRAY, W - 128, 40)
    return y + 18


def step(y, num, l1, l2=None, color=ACC):
    d.ellipse((64, y + 2, 128, y + 66), fill=color)
    d.text((96, y + 34), num, font=ITEM, fill=(10, 10, 12), anchor="mm")
    d.text((150, y), l1, font=ITEM, fill=WHITE)
    y += 46
    if l2:
        y = wrap(l2, 150, y, SUB, GRAY, W - 150 - 64, 38)
    return y + 34


y = 60
logo = Image.open("res/drawable/brand_logo.png").convert("RGBA")
lw = 220
lh = int(logo.size[1] * lw / logo.size[0])
logo = logo.resize((lw, lh), Image.LANCZOS)
canvas.paste(logo, ((W - lw) // 2, y), logo)
y += lh + 34
d.text((W // 2, y), "Study Helper", font=TITLE, fill=WHITE, anchor="ma"); y += 72
d.text((W // 2, y), "安装 + 使用 + 排障 + 安全 一图流", font=SUB, fill=GRAY, anchor="ma"); y += 64

y = divider(y)
y = section(y, "① 怎么装", "微信里收到的 apk 会显示成问号图标，这是正常的。")
y = step(y, "1", "点文件 → 右上角「···」", "选「用其他应用打开」→ 文件管理 或 应用安装程序")
y = step(y, "2", "或者先保存再自己找", "文件管理 →「下载」或「微信」文件夹 → 点那个 apk")
y = step(y, "3", "系统问「允许安装未知应用」", "点允许 → 继续安装 → 打开 App")

y = divider(y)
y = section(y, "② 怎么用", "第一次打开先给「无障碍服务」授权，否则拦截和倒计时都不工作。")
y = step(y, "1", "开始学习", "选 15 / 25 / 45 分钟，再选休息 5 / 10 分钟，点「开始学习」")
y = step(y, "2", "学习时段被锁", "除电话、短信、系统应用、DSH 外，其它 App 打开就自动收起")
y = step(y, "3", "想用微信要申请", "点「微信放行5分钟」，到点自动踢出，之后 10 分钟冷却")
y = step(y, "4", "大倒计时", "点「横屏大倒计时」放桌上；「换背景图」学习时不可用")
y = step(y, "5", "B站 防刷", "点进竖屏视频看这一条，上滑换条会被退回首页。仅对 B站生效")
y = step(y, "6", "麦香鱼", "屏幕上的小宠物，会动、拦到会抖，点她报今天拦了几次")
y = step(y, "7", "两台设备同步", "同一 WiFi 勾选同步，两边同步码填一样，就能一起开始、一起结束")
y = step(y, "8", "结束学习", "要点两次：确认 → 狠心离开，才算真的结束")

y = divider(y)
y = section(y, "③ 装不上 / 被拦住怎么办", "这一步最容易卡住，按下面顺序试。", WARN)

y = step(y, "1", "提示「未经安全检测 / 有风险」",
         "点「仍然安装」或「继续安装」。看不到这个按钮，就把手机断网（关 WiFi 和数据），再点一次安装。", WARN)
y = step(y, "2", "提示「纯净模式」不让装",
         "去关掉：小米/红米「设置 → 应用设置 → 应用管理 → 右上角 ⚙ → 纯净模式」；"
         "华为/荣耀「设置 → 安全 → 纯净模式 → 退出」；OPPO/vivo「设置 → 安全 → 安装外部来源应用 → 允许」。", WARN)
y = step(y, "3", "无障碍开关打不开 / 自己弹回去",
         "设置 → 应用管理 → 点 Study Helper → 右上角「⋮」→「允许受限制的设置」"
         "（有的机型叫「允许应用获取权限」）→ 再回去开无障碍。"
         "小米、联想 ZUI、多数安卓 13 以上机型都是这条路径。", WARN)
y = step(y, "4", "用一会儿就失效",
         "省电策略改成「无限制」、允许「自启动」、最近任务里把这个 App 锁定。"
         "有些机型还要在「无障碍」里把它设为「自动启动」。", WARN)
y = step(y, "5", "拦截完全不生效",
         "确认三件事：无障碍是开的、后台小宠物还在屏幕上、学习模式已开始（右上角有小计时牌）。"
         "宠物不见了 = 服务被系统杀了，回 App 重新开一次。", WARN)

y = divider(y)
y = section(y, "④ 它安全吗（权限说明）", "它要的权限看着吓人，但每一件都对应一个具体功能。", BLUE)

def bullet(y, text, color=BLUE):
    d.ellipse((72, y + 16, 88, y + 32), fill=color)
    return wrap(text, 110, y, SUB, GRAY, W - 110 - 64, 38) + 12

y = bullet(y, "无障碍：只知道你打开了哪个 App、读 B站 页面上的文字；读不到你输入的内容，也不上传。")
y = bullet(y, "悬浮窗：屏幕上的小宠物和右上角计时牌。")
y = bullet(y, "常驻通知：防止后台被系统清掉，划掉就等于杀了服务。")
y = bullet(y, "网络：只在同一个 WiFi 里同步两台设备的学习状态，不连任何服务器。")
y = bullet(y, "673KB，没有广告 SDK、没有统计 SDK、没有云端账号。")

y += 6
d.text((64, y), "校验安装包有没有被替换（SHA256）", font=ITEM, fill=WHITE); y += 50
for seg in ["d4dfafe83bf49c9183de7fe694a4dd9a",
            "855ee3fda1558308a319acb126363fa5"]:
    d.text((64, y), seg, font=SUB, fill=BLUE); y += 38
y = wrap("用文件管理器或电脑算一下 SHA256，和上面一致就说明拿到的是原包。每版都不一样，以随包发布的为准。",
         64, y + 8, FOOT, GRAY, W - 128, 36)
y = wrap("作者本人直接发出来的包，就是原包，不用校验；只有经别人转手（群转发、网盘转载）才需要比对一下。",
         64, y + 6, FOOT, ACC, W - 128, 36)

y = divider(y)
y = wrap("只有安卓能用，iPhone 装不了。建议用网盘或浏览器链接发下载地址。", 64, y, FOOT, GRAY, W - 128, 36)
y = wrap("不联网、不上传数据；只拦「打开哪个 App」，拦不到你在某个 App 里做什么。", 64, y + 6, FOOT, GRAY, W - 128, 36)

img = canvas.crop((0, 0, W, min(4200, y + 70)))
img.save("/sdcard/Download/DSH-Go/StudyHelper-完整教程.png")
print(img.size)
