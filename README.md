# AyX Guard

Owner-consent anti-theft app (`ayx.guard`). Sirf apne phone ke liye.
Pehli screen par consent + password setup hai; protection notification
hamesha dikhti hai, kuch hidden nahi.

## Features
- Device Admin: uninstall block, remote lock. Band karna app ke andar
  password-gated hai. (Android settings se admin band karna system-level
  par roka nahi ja sakta — phone lock mazboot rakho.)
- Accessibility app lock (foreground app detection only, screen content
  nahi padhta — `canRetrieveWindowContent=false`).
- Location upload imayx.in panel (normal 15 min, lost mode 1 min).
- Lost mode: front photo frames, voice recording 60s, wrong-password photo.
- Live camera: abhi photo frames har minute; TODO WebRTC live stream.
- Video: screen recording (system consent dialog ke saath, Android rule);
  TODO CameraX video file.
- SMS commands trusted number + password se: LOCK / LOST / FOUND /
  LOCATE / PHOTO / VOICE / DATA.
- Call log, SMS, notifications, files owner panel/data screen me.
- Ads unlock: first install 1.5 hr free, 1 ad = 2 hr (imayx.in watch-time
  backend, admin panel se change). UI lock hone par bhi protection chalti hai.
- AyXlate cards UI: AMOLED black, 50dp pill header, 22dp cards, green accent.

## Backend (imayx.in) — TODO server side
Watch-time endpoints live hain (`/api/v1/device/register`,
`/watch/status`, `/ads/start`). Guard ke liye ye add karne hain:
- `POST /api/v1/guard/location`
- `POST /api/v1/guard/event`
- `POST /api/v1/guard/media` (base64, max 8MB)
- `GET /api/v1/guard/commands` + `POST /api/v1/guard/commands/ack`
- Admin panel me Guard section: map/location, photo, commands buttons.
FCM delivery ke liye google-services.json + plugin lagega; bina FCM ke
app 2 min me commands poll karta hai.

## Build
AGP 8.7.3, Kotlin 1.9.24, Compose BOM 2024.09, material 1.12.0,
values + values-night AppTheme. CI: `.github/workflows/build.yml`
(keystore secrets optional, V1+V2+V3 signing jab secrets hon).
