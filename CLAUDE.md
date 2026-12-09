# CLAUDE.md — jumboapp

점보포토 모바일 웹(`https://m.jumbo.co.kr`)을 **웹 서버 수정 없이** 감싸는 Capacitor 8 하이브리드 앱(Android·iOS).
WebView 가 운영 사이트를 직접 로드한다(`capacitor.config.json` `server.url`) — 웹 화면 변경은 이 저장소가 아니라 사이트 쪽에서 일어난다.
상태: 개발 중 · 스토어 미출시(README 「검증 상태」 — 실로그인 POST·결제 앱 전환·릴리스 서명·스토어 업로드 미검증).

## 좌표

| | 값 |
|---|---|
| GitHub | `papascompany/jumboapp` — **PUBLIC** 저장소 · 기본 브랜치 `main` |
| 앱 ID | `kr.co.jumbo.app` · 앱 이름 `점보포토` (Android `applicationId` · iOS `PRODUCT_BUNDLE_IDENTIFIER` 동일) |
| 버전 | Android `android/app/build.gradle` `versionCode`/`versionName` · iOS `MARKETING_VERSION`/`CURRENT_PROJECT_VERSION` — 업로드마다 빌드 번호 +1 |
| 배포 | CI·자동 배포 없음(`.github/workflows` 없음). 스토어 업로드는 수동 — 절차는 README 「Android/iOS 빌드·배포」 |

## 명령 (package.json · README)

```bash
npm install           # 최초 1회 — @capacitor/cli 포함(README 「로컬 준비」)
npm run sync          # = cap sync — www/ 를 양 플랫폼 public/ 으로 복사
npm run check         # node --check www/jumbo-inject.js
npm run open:android  # / open:ios
cd android && ./gradlew bundleRelease   # AAB → android/app/build/outputs/bundle/release/
```
- `npm test` 는 placeholder(항상 실패) — 테스트 스위트 없음.
- 요구 환경: Node 22+, JDK 21(JDK 17 은 `invalid source release: 21`), Xcode 26+, iOS 는 SPM(CocoaPods 불필요). 에뮬레이터 DNS 함정은 README 「검증 상태」.

## 구조 요약

- `www/jumbo-inject.js` — 주입 스크립트 **단일 원본**. 플랫폼 `public/` 사본은 gitignored 생성물이니 직접 고치지 말고 원본 수정 후 `npx cap sync`.
- `android/app/src/main/java/kr/co/jumbo/app/JumboBridgePlugin.java` · `ios/App/App/JumboBridgePlugin.swift` — 네이티브 보정(주입·http→https 승격·결제 앱 스킴·스토어 폴백).
- `android/app/src/main/res/xml/network_security_config.xml`(cleartext 는 `jumbo.co.kr` 만) · `ios/App/App/Info.plist`(ATS 예외 · `LSApplicationQueriesSchemes`).
- 앱이 대신 처리하는 사이트 문제 목록은 README 「웹 무수정을 위해 앱이 대신 처리하는 것」.

## 주의 (근거: README · `capacitor.config.json`)

- **앱 실행 검증은 곧 운영 사이트 조작이다** — WebView 가 `server.url`(운영 `https://m.jumbo.co.kr/`)을 직접 로드하고 저장소에 스테이징 URL 설정이 없다. 앱에서의 로그인 POST·사진 업로드·주문·결제는 실계정·실데이터·실결제다(README 배포 5단계의 「로그인·사진 업로드·결제 전 과정 확인」 포함). 이 동작은 오너 승인과 오너가 정한 계정으로만 하고, 스스로는 렌더링·주입 확인(README 「검증 상태」 방식)까지만 한다.
- **결제 앱 스킴은 세 곳을 함께 갱신**: `JumboBridgePlugin.java` `SCHEME_TO_PACKAGE` · `JumboBridgePlugin.swift` `schemeToAppStoreId` · `Info.plist` `LSApplicationQueriesSchemes`.
- **Android `WebViewListener` 는 `load()` 가 아니라 `handleOnStart()` 에서 등록** — Capacitor 8.5 가 `load()` 뒤에 리스너 목록을 교체해 주입이 통째로 사라진다(실제로 밟음). 1차 주입은 `addDocumentStartJavaScript`.
- 네이버·카카오 로그인 버튼은 **iOS 에서만 숨긴다**(Apple 심사 4.8 — Sign in with Apple 의무 회피). Android 는 노출이 의도다.
- `Info.plist` ATS 예외는 서버 TLS 가 ECDHE/TLS 1.3 을 지원하기 전에는 제거하지 않는다.
- 사이트 자체 결함(Swiper 오류·옛 mpod 스킴 호출 등)은 앱 원인이 아니다 — README 「검증 상태」 목록과 대조한 뒤 앱 수정 여부를 정한다.
- 업로드 키스토어(`*.keystore`·`*.jks`, 경로 무관)·`keystore.properties` 는 gitignored. 저장소가 **공개**이므로 서명 정보·계정 정보를 커밋·문서에 넣지 않는다. 현재 `build.gradle` 에 `signingConfigs.release` 는 연결돼 있지 않다(README 2단계 미수행).
- `capacitor.config.json` 의 `android.webContentsDebuggingEnabled` 는 `false` 가 커밋 기준값이다(CDP 확인용으로 켰다면 커밋 전 되돌린다). `allowMixedContent: true` 는 사이트의 http 리소스 혼재 대응(README 「웹 무수정…」 표)이라 사이트가 https 로 정리되기 전에는 끄지 않는다.

## 상태·인계

별도 STATUS/HANDOFF 파일 없음. 검증 이력·미완료 항목의 정본은 `README.md` 「검증 상태」 절.
