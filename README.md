# 점보포토 하이브리드 앱 (jumboapp)

`https://m.jumbo.co.kr` 모바일 웹을 **웹 서버 수정 없이** Android·iOS 앱으로 감싸는 Capacitor 8 프로젝트다.
앱 번들에 웹을 넣지 않고 WebView가 운영 사이트를 직접 로드하므로, 웹이 바뀌면 앱도 즉시 반영된다.

- appId: `kr.co.jumbo.app` / appName: `점보포토`
- Capacitor 8.5.x, Node 22+, iOS 15.0+, Android minSdk 24 / targetSdk 36

## 구조

| 경로 | 역할 |
|---|---|
| `capacitor.config.json` | `server.url`, UA 접미사(`JumboApp/1.0`), allowNavigation |
| `www/jumbo-inject.js` | **단일 원본** 주입 스크립트. `npx cap sync`로 양 플랫폼 `public/`에 복사된다 |
| `android/app/src/main/java/kr/co/jumbo/app/JumboBridgePlugin.java` | Android 네이티브 보정 (스크립트 주입, http→https, 결제 앱 스킴, 스토어 폴백) |
| `android/app/src/main/java/kr/co/jumbo/app/MainActivity.java` | 플러그인 등록 |
| `android/app/src/main/res/xml/network_security_config.xml` | `jumbo.co.kr`에만 cleartext 허용 |
| `android/app/src/main/AndroidManifest.xml` | networkSecurityConfig, `<queries>`, CAMERA 선택 권한 |
| `ios/App/App/JumboBridgePlugin.swift` | iOS 네이티브 보정 (WKUserScript 주입, http→https, 결제 앱 스킴, App Store 폴백) |
| `ios/App/App/JumboViewController.swift` | 플러그인 등록, 스와이프 뒤로가기 |
| `ios/App/App/Info.plist` | ATS 예외, `LSApplicationQueriesSchemes`, 카메라·사진 권한 문구, 세로 고정 |

### 웹 무수정을 위해 앱이 대신 처리하는 것

| 사이트 상태 | 앱 처리 |
|---|---|
| 서버 TLS에 ECDHE 암호군 없음 → iOS ATS 불통과 | `NSAllowsArbitraryLoadsInWebContent` + `jumbo.co.kr` 예외 도메인 |
| 로그인 폼 action이 `http://` | 주입 스크립트가 submit 시점과 DOM 로드 시 `https://`로 승격 (POST 본문 유지) |
| `http://jumbo.co.kr` 이미지·링크 혼재 | 네이티브 http→https 승격 + Android cleartext 도메인 허용 + 주입 스크립트 치환 |
| `window.open` 팝업 결제·로그인 | 같은 WebView 안 이동으로 교체 |
| 2015년 Android 앱 브릿지 `window.android.*` 호출 잔존 | no-op shim 제공 |
| 카드·은행·인증 앱 스킴 (`ispmobile://` 등) | 외부 앱 실행, 미설치 시 Play 스토어 / App Store 이동 |
| 네이버·카카오 로그인 버튼 (Apple 심사 4.8) | **iOS에서만** 숨김. Android는 그대로 노출 |

## 로컬 준비 (빌드 머신)

```bash
npm install
npx cap sync
```

- Android: Android Studio(최신) + JDK 21(Capacitor 8 요구), SDK Platform 36, build-tools 36.0.0
- iOS: macOS + Xcode 26 이상 (2026-04-28부터 iOS 26 SDK 빌드만 업로드 가능). CocoaPods 불필요 (SPM 사용)

## Android 빌드·배포

1. 업로드 키 생성 (한 번만, 분실 금지):
   ```bash
   keytool -genkeypair -v -keystore android/jumbo-upload.keystore -alias jumbo -keyalg RSA -keysize 2048 -validity 10000
   ```
2. `android/keystore.properties`(gitignored)에 경로·비밀번호를 적고 `android/app/build.gradle`의 `signingConfigs.release`에 연결한다.
3. 버전 올리기: `android/app/build.gradle`의 `versionCode`(정수, 업로드마다 +1), `versionName`.
4. AAB 빌드:
   ```bash
   cd android && ./gradlew bundleRelease
   ```
   산출물: `android/app/build/outputs/bundle/release/app-release.aab`
5. Play Console: 앱 생성 → Play App Signing 사용 → 데이터 보안 양식·개인정보처리방침 URL → **내부 테스트** 트랙에 업로드 → 실기기에서 로그인·사진 업로드·결제 전 과정 확인 → 프로덕션 승격.
   - 개인 개발자 계정(2023-11 이후 생성)은 테스터 12명 × 14일 비공개 테스트가 선행 조건. 조직 계정(D-U-N-S 필요)은 면제.

## iOS 빌드·배포

1. `npx cap open ios` → Xcode에서 `App` 타겟 → Signing & Capabilities → Team 선택 (자동 서명).
2. 버전 올리기: General 탭의 `Version`(MARKETING_VERSION), `Build`(CURRENT_PROJECT_VERSION, 업로드마다 +1).
3. 앱 아이콘·런치 스크린: `ios/App/App/Assets.xcassets`, `android/app/src/main/res/mipmap-*` 교체 (현재 Capacitor 기본 아이콘).
4. Product → Archive → Distribute App → App Store Connect 업로드 → TestFlight 실기기 검증.
5. App Store Connect: App Privacy(수집 데이터), 스크린샷, 심사 메모에 **테스트 계정과 결제 테스트 방법**을 기재.
   - 심사 4.2(최소 기능) 대응: 1차 제출 전 푸시 알림(`@capacitor/push-notifications` + Firebase) 등 네이티브 기능 1개 이상 추가를 권장.
   - 심사 4.8: 소셜 로그인은 iOS에서 숨겨져 있어 Sign in with Apple 의무가 발생하지 않는다.

## 운영 시 유지보수 포인트

- 결제 앱 스킴 목록: `JumboBridgePlugin.java`의 `SCHEME_TO_PACKAGE`, `JumboBridgePlugin.swift`의 `schemeToAppStoreId`, `Info.plist`의 `LSApplicationQueriesSchemes`. PG사 가이드 변경 시 세 곳을 함께 갱신한다.
- 주입 스크립트 수정 후에는 반드시 `npx cap sync`.
- Android 주입은 `WebViewCompat.addDocumentStartJavaScript`(WebView 92+)가 1차, `WebViewListener.onPageLoaded`가 보조다. 리스너는 `load()`가 아니라 `handleOnStart()`에서 등록해야 한다. Capacitor 8.5의 `Bridge.Builder.create()`가 플러그인 `load()` 뒤에 `setWebViewListeners()`로 목록을 교체해 `load()`에서 넣은 리스너가 사라지기 때문이다.
- 서버 TLS가 ECDHE/TLS 1.3을 지원하게 되면 `Info.plist`의 ATS 예외를 제거할 수 있다.
- 사이트에 남은 보안 과제(앱이 해결하지 못함): 공개 JS 주석의 네이버 OAuth Client Secret 노출(재발급 필요), 운영 페이지의 `test-pay.naver.com` 스크립트, Apache 2.2 / PHP 5.2 EOL.

## 검증 상태 (2026-10-29)

- 완료(정적): `npx cap sync` 정상, 주입 스크립트 syntax 검사, jsdom으로 실제 로그인·메인 페이지 HTML에 주입해 http→https 치환·`window.open` 교체·`window.android` shim·iOS 소셜 로그인 숨김 확인. Capacitor 8.5.3 API 시그니처 대조.
- 완료(컴파일, 이 머신): Android `./gradlew assembleDebug bundleRelease` 성공 (JDK 21.0.13, AGP 8.13.0, Gradle 8.14.3, compileSdk/targetSdk 36, minSdk 24). 산출물 `app-debug.apk`(약 4.1MB)와 `app-release.aab`(약 3.0MB, 미서명). APK/AAB 안에 `assets/public/jumbo-inject.js`, `JumboBridgePlugin` 클래스, `networkSecurityConfig`, `<queries>`, CAMERA 권한 포함 확인.
- 완료(컴파일, 이 머신): iOS `xcodebuild -scheme App -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build` 성공 (Xcode 27.1, iOS 27.1 SDK, SPM으로 capacitor-swift-pm 8.5.3 해석). 오류 0. 번들에 `public/jumbo-inject.js`, ATS 예외, `JumboBridgePlugin`/`JumboViewController` 심볼(Xcode 27 Debug 빌드에서는 `App.debug.dylib`에 위치) 포함 확인.
- 로컬 환경(에뮬레이터): `avdmanager create avd -n jumbo_api36 -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_8`. 호스트가 Tailscale MagicDNS(100.100.100.100)를 쓰면 에뮬레이터 안에서 DNS가 실패하므로 `emulator -avd jumbo_api36 -dns-server 8.8.8.8,1.1.1.1`로 실행한다.
- 로컬 환경: JDK는 Homebrew `openjdk@21`(`/opt/homebrew/opt/openjdk@21`), Android SDK는 Homebrew cask `android-commandlinetools`(`/opt/homebrew/share/android-commandlinetools`, `android/local.properties`의 `sdk.dir`로 지정). JDK 17로는 `capacitor-android`가 `invalid source release: 21`로 실패한다.
- 완료(iOS 시뮬레이터 실행, 2026-10-29, iPhone 17 / iOS 27.0): 앱 기동 → `https://m.jumbo.co.kr/main/` 메인 렌더링(ATS 예외 동작). 주입 스크립트 실행 로그 `[JumboApp] inject ios` 확인. 햄버거 → `/mypage/left_menu`, 장바구니 → 서버가 `http://…/member/login.php`로 302 → 플러그인이 https로 승격 → 로그인 페이지 로드. 로그인 페이지에서 네이버/카카오 버튼이 iOS에서만 숨겨짐(브라우저 기준 화면과 비교 확인).
- 사이트 자체 문제(앱 원인 아님, 일반 모바일 브라우저에서도 동일): 메인 페이지의 Swiper 초기화 오류(`swiper.js:4656 classList`)로 `.popup-ajax` 핸들러가 바인딩되지 않아 햄버거가 레이어 대신 전체 페이지로 이동함. 드로어의 "로그인 >" 링크는 ajax 결과를 넣을 `#aj-loadContr`가 해당 페이지에 없어 아무 동작도 하지 않음(장바구니·마이페이지 경로로 로그인 유도됨). 어두운 배경 페이지(`left_menu`, `login.php`)에서 푸터 회사정보가 상단에 겹쳐 보임. 사이트가 `iosfunc://getPushToken`, `mpod.jumbo://configapp` 등 과거 iOS 앱(mpod) 전용 스킴을 호출하며, 앱은 이를 외부 스킴으로 취급해 무시한다.
- 완료(Android 에뮬레이터 실행, 2026-10-29, Pixel 8 AVD / Android 16 API 36, WebView 133): 앱 기동 → 메인 렌더링. 첫 빌드에서는 주입이 전혀 실행되지 않았는데, 원인은 `load()`에서 등록한 `WebViewListener`를 Capacitor가 버리는 문제였다(위 유지 보수 항목 참고). `addDocumentStartJavaScript` + `handleOnStart()` 등록으로 수정 후 DevTools(CDP)로 확인: `window.__jumboApp={platform:"android"}`, `html.jumbo-app`, `#jumbo-app-style`, MutationObserver 동작, `a[href^="http://"]` 0개. 햄버거 → 장바구니 → 서버 302 `http://…/login.php` → Java 플러그인이 https로 승격(로그 "http → https 승격") → 로그인 페이지. 로그인 폼 action이 `https://m.jumbo.co.kr/member/indb.php`로 치환됨. 네이버/카카오 버튼은 Android에서 의도대로 표시됨(href는 https로 치환).
- 미완료: **실제 로그인 POST(계정 필요), 결제 앱 전환, 릴리스 서명(keystore), 스토어 업로드는 검증되지 않았다.**
