import UIKit
import Capacitor

/// Capacitor 기본 뷰 컨트롤러를 상속해 로컬 플러그인(JumboBridge)을 등록한다.
class JumboViewController: CAPBridgeViewController {

    override open func capacitorDidLoad() {
        bridge?.registerPluginInstance(JumboBridgePlugin())
    }

    override open func viewDidLoad() {
        super.viewDidLoad()
        // 사파리처럼 왼쪽 가장자리 스와이프로 뒤로 가기
        webView?.allowsBackForwardNavigationGestures = true
    }
}
