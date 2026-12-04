package kr.co.jumbo.app;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 로컬 플러그인은 super.onCreate() 전에 등록해야 한다.
        registerPlugin(JumboBridgePlugin.class);
        super.onCreate(savedInstanceState);
    }
}
