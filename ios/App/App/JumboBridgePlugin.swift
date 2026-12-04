import Foundation
import Capacitor
import UIKit
import WebKit

/// 웹(m.jumbo.co.kr)을 수정하지 않고 앱 안에서만 처리하는 네이티브 보정.
///  1. 모든 페이지에 public/jumbo-inject.js 를 WKUserScript 로 주입
///  2. http://*.jumbo.co.kr 이동을 https 로 승격 (POST 는 주입 스크립트가 폼 action 을 처리)
///  3. http/https 외 스킴(ispmobile://, kftc-bankpay:// 등 결제·은행 앱)을 외부 앱으로 전달,
///     미설치 시 App Store 로 안내
///  4. 그 외 http/https 이동은 모두 WebView 안에 유지 (결제·로그인 콜백이 앱 세션으로 돌아오도록)
@objc(JumboBridgePlugin)
public class JumboBridgePlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "JumboBridgePlugin"
    public let jsName = "JumboBridge"
    public let pluginMethods: [CAPPluginMethod] = []

    private static let inAppSchemes: Set<String> = ["http", "https", "about", "data", "blob", "file", "javascript"]

    /// 앱 스킴 → App Store ID. PG 연동 가이드의 최신 목록과 대조해 유지한다.
    private static let schemeToAppStoreId: [String: String] = [
        "ispmobile": "369125087",
        "kftc-bankpay": "398456030",
        "shinhan-sr-ansimclick": "572462317",
        "smshinhanansimclick": "572462317",
        "hdcardappcardansimclick": "702653088",
        "smhyundaiansimclick": "702653088",
        "kb-acp": "695436326",
        "mpocket.online.ansimclick": "535125356",
        "lotteappcard": "688047200",
        "lottesmartpay": "668497947",
        "cloudpay": "847268987",
        "hanawalletmembers": "847268987",
        "nhallonepayansimclick": "1177889176",
        "nhappcardansimclick": "1177889176",
        "citispay": "1179759666",
        "citimobileapp": "1179759666",
        "wooripay": "1201113419",
        "lpayapp": "1036098908",
        "payco": "924292102",
        "supertoss": "839333328",
        "kakaotalk": "362057947",
        "kakaopay": "362057947",
        "naversearchapp": "393499958",
        "shinsegaeeasypayment": "1107305498",
        "chaipayment": "1459979272",
        "tauthlink": "1141258007",
        "ktauthexternalcall": "1134371550",
        "upluscorporation": "1147394645"
    ]

    public override func load() {
        guard let webView = bridge?.webView else {
            CAPLog.print("⚡️  JumboBridge: webView 가 없어 주입 스크립트를 등록하지 못했습니다")
            return
        }
        guard let script = Self.loadInjectScript() else {
            CAPLog.print("⚡️  JumboBridge: public/jumbo-inject.js 를 찾을 수 없습니다 (npx cap sync 필요)")
            return
        }
        let controller = webView.configuration.userContentController
        controller.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        controller.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentEnd, forMainFrameOnly: true))
    }

    private static func loadInjectScript() -> String? {
        guard let url = Bundle.main.url(forResource: "jumbo-inject", withExtension: "js", subdirectory: "public") else {
            return nil
        }
        return try? String(contentsOf: url, encoding: .utf8)
    }

    public override func shouldOverrideLoad(_ navigationAction: WKNavigationAction) -> NSNumber? {
        guard let url = navigationAction.request.url, let scheme = url.scheme?.lowercased() else {
            return nil
        }
        #if DEBUG
        let isMain = navigationAction.targetFrame?.isMainFrame ?? true
        CAPLog.print("⚡️  JumboBridge: nav type=\(navigationAction.navigationType.rawValue) main=\(isMain) \(url.absoluteString)")
        #endif

        if scheme == "http", Self.isJumboHost(url.host) {
            if navigationAction.request.httpMethod?.uppercased() == "POST" {
                // POST 본문은 재요청으로 승격할 수 없다. 주입 스크립트가 submit 시점에 action 을 https 로 바꾼다.
                return false
            }
            var components = URLComponents(url: url, resolvingAgainstBaseURL: false)
            components?.scheme = "https"
            if let https = components?.url {
                CAPLog.print("⚡️  JumboBridge: http → https 승격 \(https.absoluteString)")
                DispatchQueue.main.async { [weak self] in
                    self?.bridge?.webView?.load(URLRequest(url: https))
                }
                return true
            }
            return nil
        }

        if Self.inAppSchemes.contains(scheme) {
            // WebView 안에서 그대로 로드 (PG·로그인 콜백이 앱 세션으로 돌아오도록 외부 브라우저로 보내지 않음)
            return false
        }

        openExternal(url, scheme: scheme)
        return true
    }

    private static func isJumboHost(_ host: String?) -> Bool {
        guard let host = host?.lowercased() else { return false }
        return host == "jumbo.co.kr" || host.hasSuffix(".jumbo.co.kr")
    }

    private func openExternal(_ url: URL, scheme: String) {
        CAPLog.print("⚡️  JumboBridge: 외부 스킴 \(scheme) → \(url.absoluteString)")
        DispatchQueue.main.async {
            let app = UIApplication.shared
            if app.canOpenURL(url) {
                app.open(url, options: [:], completionHandler: nil)
                return
            }
            if let storeId = Self.schemeToAppStoreId[scheme],
               let store = URL(string: "https://apps.apple.com/kr/app/id\(storeId)") {
                app.open(store, options: [:], completionHandler: nil)
                return
            }
            // canOpenURL 이 false 여도(LSApplicationQueriesSchemes 미등록) 열기를 시도한다.
            app.open(url, options: [:]) { ok in
                if !ok { CAPLog.print("⚡️  JumboBridge: 외부 스킴 처리 앱 없음 \(url.absoluteString)") }
            }
        }
    }
}
