import subprocess as sp, time, re, os, xml.etree.ElementTree as ET
os.makedirs("out",exist_ok=True); L=open("out/log.txt","w")
def sh(c,t=60):
    r=sp.run(["adb","shell",c],capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
def say(*a): print(*a,flush=True); print(*a,file=L,flush=True)
i=0
def shot(n):
    global i; i+=1
    open(f"out/{i:02d}-{n}.png","wb").write(sp.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
def nodes():
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml")
        x=sh("cat /sdcard/u.xml")
        try: return [(n.get("text") or "",n.get("content-desc") or "",list(map(int,re.findall(r"\d+",n.get("bounds"))))) for n in ET.fromstring(x[x.index("<?xml"):]).iter("node")]
        except Exception: time.sleep(1)
    return []
def texts(): return [t for t,_,_ in nodes() if t]
def tap(s,need=True):
    for t,d,b in nodes():
        if t==s or d==s: sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1.2); return True
    if need: say("!! NINCS:",s,"| ",texts())
    return False
def check(n,ok): say("OK  " if ok else "HIBA",n)
def has(s): return any(s in t for t in texts())
P="hu.miki.fokusz"
say(sp.run("adb install -r app/build/outputs/apk/release/app-release.apk",shell=True,capture_output=True,text=True).stdout)
sh("wm size 1080x2400; wm density 450; settings put global auto_time 0; settings put system screen_off_timeout 15000; svc power stayon false")
sp.run(["adb","root"],capture_output=True); time.sleep(4); sp.run(["adb","wait-for-device"])
sh("setprop persist.sys.timezone Europe/Budapest"); 
def date(s): sh(f"date {s}"); sh("am broadcast -a android.intent.action.TIME_SET"); time.sleep(1)
date("010409002027.00")
for p in ["READ_CALENDAR","POST_NOTIFICATIONS","BLUETOOTH_CONNECT"]: sh(f"pm grant {P} android.permission.{p}")
sh(f"cmd package set-home-activity {P}/.MainActivity"); 
def home(): sh("input keyevent 3"); time.sleep(2)
def panel():
    sh("input swipe 200 1500 900 1500 200"); time.sleep(1.5)
home(); shot("elso"); say(texts()); sh("input tap 540 1500"); time.sleep(1.5); 
panel(); shot("kartya-ures"); say(texts())
check("kártya: Felsőtest 30/30", has("Felsőtest") and has("30 mp munka, 30 mp pihenő") and has("Újonc, ma indul"))
tap("2 perc"); shot("ketperc"); tap("Megvolt") or tap("MEGVOLT"); check("2 perc: 1 nap, nem lép", has("Újonc, 1 nap") and has("Felsőtest")); shot("kartya-2perc")
tap("Kész"); check("2 percesből teljes", has("Mai kész") and has("Holnap: Láb és törzs") and has("Újonc, 1 nap")); shot("kartya-kesz")
tap("Visszavonás"); check("visszavonás", has("Felsőtest") and has("Újonc, ma indul"))
tap("Felsőtest"); shot("terv"); say(texts()); check("figyelmeztetés", has("mellkasi panasznál"))
tap("Keményebb"); check("keményebb", has("3 másodperc le, robbanás fel")); 
tap("Indítás, 15 perc"); shot("ora-bemelegites"); say(texts())
time.sleep(17); check("képernyő ébren 15 mp után", "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness="))
for _ in range(4): tap("Következő")
shot("ora-munka"); say(texts()); check("1. kör, fekvőtámasz", has("1. kör a 3-ból") and has("Fekvőtámasz"))
# valódi idő
def left():
    for t in texts():
        m=re.match(r"még (\d+):(\d\d)",t)
        if m: return int(m[1])*60+int(m[2])
a=left(); t0=time.time(); sh("am start -a android.settings.SETTINGS"); time.sleep(40); home(); b=left(); el=time.time()-t0
say("háttérben:",a,"->",b,"eltelt",round(el)); check("háttérben sem csúszik, visszatér az órához", b is not None and abs((a-b)-el)<5)
tap("Szünet"); a=left(); time.sleep(5); check("szünet áll", left()==a and has("Folytatás")); shot("ora-szunet"); tap("Folytatás")
home(); shot("felretett"); check("félretett edzés jelzése", has("Az edzés fut ›")); tap("Az edzés fut ›")
sh(f"am crash {P}"); time.sleep(3); home(); time.sleep(2); shot("folyamat-ujraindult"); say(texts())
if has("Újraindítás"): say("(összeomlás-képernyő, szándékos)"); tap("Újraindítás"); time.sleep(3)
check("folyamat újraindulása után folytatódik", left() is not None)
tap("Kilépés"); shot("kilepes"); tap("Kilépés") if not has("Kilépsz?") else None
for t,d,b in nodes():
    if t.lower()=="kilépés" and b[0]>300: sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}")
time.sleep(1.5); home(); panel(); check("kilépés nem pipál", has("Újonc, ma indul") and has("Felsőtest"))
# teljes végigfutás Következővel
def runall(k):
    tap("Indítás")
    for _ in range(k): tap("Következő",need=False)
runall(30); time.sleep(1); shot("megvolt"); check("végén bepipál", has("Megvolt") and has("Holnap: Láb és törzs")); tap("Rendben")
check("kártya is kész", has("Mai kész"))
# Hátralépő kitörés
date("010509002027.00"); home(); sh("input tap 540 1500"); time.sleep(1); panel(); check("2. nap: Láb és törzs", has("Láb és törzs"))
tap("Indítás"); [tap("Következő") for _ in range(6)]; shot("hatralepo-kitores"); check("Hátralépő kitörés", has("Hátralépő kitörés")); 
[tap("Következő",need=False) for _ in range(24)]; tap("Rendben")
for d,nev in [("06","Kondi"),("07","Felsőtest"),("08","Láb és törzs")]:
    date(f"01{d}09002027.00"); home(); sh("input tap 540 1500"); time.sleep(1); panel(); check(nev,has(nev)); tap("Kész")
date("010909002027.00"); home(); sh("input tap 540 1500"); time.sleep(1); panel(); shot("kartya-felmero"); check("6. = Felmérő", has("Felmérő"))
tap("Felmérő"); shot("felmero-terv"); tap("Indítás, 15 perc"); [tap("Következő") for _ in range(10)]; shot("felmero-plank"); time.sleep(5); tap("Következő"); tap("Következő"); shot("felmero-urlap"); say(texts())
for name,v in [("Fekvőtámasz",22),("Felülés",31),("Guggolás",40)]: tap(name); sh(f"input text {v}")
sh("input keyevent 4"); time.sleep(1); shot("urlap-kitoltve"); tap("Mentés"); shot("felmero-megvolt"); check("felmérő kész, Őrvezető", has("Őrvezető")); tap("Rendben")
shot("kartya-6-csik"); tap("Mai kész"); tap("Napló"); shot("naplo"); say(texts())
tap("január 3., üres"); check("naptár javít: 7", has("7 teljes edzés")); tap("január 3., teljes edzés"); check("vissza 6 + 2 perces", has("6 teljes edzés")); tap("január 3., 2 perces nap"); check("üres", has("6 teljes edzés, 6 nap"))
tap("Előző hónap"); 
for d in range(1,32): tap(f"december {d}., üres")
shot("naplo-december"); say(texts()); check("37 edzés: Főtörzsőrmester", has("Főtörzsőrmester"))
sh("input swipe 540 1900 540 700 300"); time.sleep(1); shot("felmerok"); say(texts())
sh("input keyevent 4"); time.sleep(1); shot("terv-45"); sh("input keyevent 4"); time.sleep(1); shot("kartya-hosszu-nev"); check("kártyán a hosszú rang", has("Főtörzsőrmester, 37 nap"))
say(sh("logcat -d -b crash | tail -40"))
