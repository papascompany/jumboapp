package kr.co.jumbo.app;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.getcapacitor.Logger;
import com.getcapacitor.Plugin;
import com.getcapacitor.WebViewListener;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 웹(m.jumbo.co.kr)을 수정하지 않고 앱 안에서만 처리하는 네이티브 보정.
 *  1. 모든 페이지에 www/jumbo-inject.js(assets/public/jumbo-inject.js) 주입
 *  2. http://*.jumbo.co.kr 이동을 https로 승격
 *  3. http/https 외 스킴(intent://, ispmobile:// 등 결제·은행 앱)을 외부 앱으로 전달,
 *     미설치 시 Play 스토어로 안내
 *  4. 그 외 http/https 이동은 모두 WebView 안에 유지 (결제·로그인 콜백이 앱 세션으로 돌아오도록)
 */
@CapacitorPlugin(name = "JumboBridge")
public class JumboBridgePlugin extends Plugin {

    private static final String TAG = "JumboBridge";
    private static final String INJECT_ASSET = "public/jumbo-inject.js";

    /** 앱 스킴 → Play 스토어 패키지. PG 연동 가이드의 최신 목록과 대조해 유지한다. */
    private static final Map<String, String> SCHEME_TO_PACKAGE = new HashMap<>();

    static {
        SCHEME_TO_PACKAGE.put("ispmobile", "kvp.jjy.MispAndroid320");
        SCHEME_TO_PACKAGE.put("kftc-bankpay", "com.kftc.bankpay.android");
        SCHEME_TO_PACKAGE.put("shinhan-sr-ansimclick", "com.shcard.smartpay");
        SCHEME_TO_PACKAGE.put("smshinhanansimclick", "com.shcard.smartpay");
        SCHEME_TO_PACKAGE.put("hdcardappcardansimclick", "com.hyundaicard.appcard");
        SCHEME_TO_PACKAGE.put("smhyundaiansimclick", "com.hyundaicard.appcard");
        SCHEME_TO_PACKAGE.put("kb-acp", "com.kbcard.cxh.appcard");
        SCHEME_TO_PACKAGE.put("mpocket.online.ansimclick", "kr.co.samsungcard.mpocket");
        SCHEME_TO_PACKAGE.put("lotteappcard", "com.lcacApp");
        SCHEME_TO_PACKAGE.put("lottesmartpay", "com.lotte.lottesmartpay");
        SCHEME_TO_PACKAGE.put("cloudpay", "com.hanaskcard.paycla");
        SCHEME_TO_PACKAGE.put("hanawalletmembers", "com.hanaskcard.paycla");
        SCHEME_TO_PACKAGE.put("nhallonepayansimclick", "nh.smart.nhallonepay");
        SCHEME_TO_PACKAGE.put("nhappcardansimclick", "nh.smart.nhallonepay");
        SCHEME_TO_PACKAGE.put("citispay", "kr.co.citibank.citimobile");
        SCHEME_TO_PACKAGE.put("citimobileapp", "kr.co.citibank.citimobile");
        SCHEME_TO_PACKAGE.put("wooripay", "com.wooricard.wpay");
        SCHEME_TO_PACKAGE.put("lpayapp", "com.lotte.lpay");
        SCHEME_TO_PACKAGE.put("lmslpay", "com.lotte.lpay");
        SCHEME_TO_PACKAGE.put("payco", "com.nhnent.payapp");
        SCHEME_TO_PACKAGE.put("supertoss", "viva.republica.toss");
        SCHEME_TO_PACKAGE.put("kakaotalk", "com.kakao.talk");
        SCHEME_TO_PACKAGE.put("naversearchapp", "com.nhn.android.search");
        SCHEME_TO_PACKAGE.put("samsungpay", "com.samsung.android.spay");
        SCHEME_TO_PACKAGE.put("shinsegaeeasypayment", "com.ssg.serviceapp.android.egiftcertificate");
        SCHEME_TO_PACKAGE.put("chaipayment", "finance.chai.app");
        SCHEME_TO_PACKAGE.put("kakaopay", "com.kakaopay.app");
        SCHEME_TO_PACKAGE.put("tauthlink", "com.sktelecom.tauth");
        SCHEME_TO_PACKAGE.put("ktauthexternalcall", "com.kt.ktauth");
        SCHEME_TO_PACKAGE.put("upluscorporation", "com.lguplus.smartotp");
    }

    private String injectScript;
    private boolean listenerRegistered;

    @Override
    public void load() {
        injectScript = readAsset(INJECT_ASSET);
        if (injectScript == null) {
            Logger.warn(TAG, "주입 스크립트를 찾을 수 없습니다: " + INJECT_ASSET + " (npx cap sync 필요)");
            return;
        }
        // iOS의 WKUserScript(atDocumentStart)에 해당. WebView 92+ 에서 지원된다.
        WebView webView = getBridge().getWebView();
        if (webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, injectScript, Collections.singleton("*"));
            Logger.debug(TAG, "addDocumentStartJavaScript 등록 (" + injectScript.length() + " chars)");
        } else {
            Logger.warn(TAG, "DOCUMENT_START_SCRIPT 미지원 WebView: 페이지 로드 완료 시점 주입만 사용");
        }
    }

    /**
     * WebViewListener는 load() 안에서 등록하면 안 된다.
     * Bridge.Builder.create()가 플러그인 load() 이후 setWebViewListeners()로 목록을 통째로 교체하기 때문에
     * (Capacitor 8.5 기준) 그 시점에 등록한 리스너가 사라진다. onStart 시점에 한 번만 등록한다.
     */
    @Override
    protected void handleOnStart() {
        super.handleOnStart();
        if (listenerRegistered || injectScript == null) {
            return;
        }
        listenerRegistered = true;
        getBridge().addWebViewListener(new WebViewListener() {
            @Override
            public void onPageLoaded(WebView webView) {
                inject(webView);
            }
        });
    }

    private void inject(WebView webView) {
        if (injectScript != null && webView != null) {
            Logger.debug(TAG, "페이지 로드 완료 주입: " + webView.getUrl());
            webView.evaluateJavascript(injectScript, null);
        }
    }

    @Override
    public Boolean shouldOverrideLoad(Uri url) {
        String scheme = url.getScheme();
        if (scheme == null) {
            return null;
        }
        scheme = scheme.toLowerCase(Locale.ROOT);

        if ("http".equals(scheme) && isJumboHost(url.getHost())) {
            Uri https = url.buildUpon().scheme("https").build();
            Logger.debug(TAG, "http → https 승격: " + https);
            getBridge().getWebView().loadUrl(https.toString());
            return true;
        }

        if ("http".equals(scheme) || "https".equals(scheme) || "about".equals(scheme)
            || "data".equals(scheme) || "blob".equals(scheme) || "javascript".equals(scheme)
            || "file".equals(scheme)) {
            // WebView 안에서 그대로 로드 (PG·로그인 콜백이 앱 세션으로 돌아오도록 외부 브라우저로 보내지 않음)
            return false;
        }

        if ("intent".equals(scheme)) {
            openIntentUri(url);
            return true;
        }

        openExternalScheme(url, scheme);
        return true;
    }

    private static boolean isJumboHost(String host) {
        if (host == null) {
            return false;
        }
        host = host.toLowerCase(Locale.ROOT);
        return host.equals("jumbo.co.kr") || host.endsWith(".jumbo.co.kr");
    }

    private void openIntentUri(Uri url) {
        try {
            Intent intent = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.setComponent(null);
            intent.setSelector(null);
            try {
                getContext().startActivity(intent);
            } catch (ActivityNotFoundException notFound) {
                String fallback = intent.getStringExtra("browser_fallback_url");
                if (fallback != null && !fallback.isEmpty()) {
                    getBridge().getWebView().loadUrl(fallback);
                } else if (intent.getPackage() != null) {
                    openMarket(intent.getPackage());
                } else {
                    Logger.warn(TAG, "intent 처리 앱 없음: " + url);
                }
            }
        } catch (Exception e) {
            Logger.error(TAG, "intent URI 파싱 실패: " + url, e);
        }
    }

    private void openExternalScheme(Uri url, String scheme) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, url);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        } catch (ActivityNotFoundException notFound) {
            String pkg = SCHEME_TO_PACKAGE.get(scheme);
            if (pkg != null) {
                openMarket(pkg);
            } else {
                Logger.warn(TAG, "외부 스킴 처리 앱 없음: " + url);
            }
        }
    }

    private void openMarket(String packageName) {
        try {
            Intent market = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + packageName));
            market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(market);
        } catch (ActivityNotFoundException e) {
            getBridge().getWebView().loadUrl("https://play.google.com/store/apps/details?id=" + packageName);
        }
    }

    private String readAsset(String path) {
        try (InputStream in = getContext().getAssets().open(path);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }
}
