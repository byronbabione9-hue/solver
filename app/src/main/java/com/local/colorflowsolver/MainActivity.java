package com.local.colorflowsolver;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* loaded from: classes2.dex */
public class MainActivity extends Activity {
    @Override // android.app.Activity
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setDecorFitsSystemWindows(false);
        ScrollView scrollView = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(1);
        int padding = Math.round(getResources().getDisplayMetrics().density * 24.0f);
        content.setPadding(padding, padding, padding, padding);
        scrollView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { // from class: com.local.colorflowsolver.MainActivity$$ExternalSyntheticLambda0
            @Override // android.view.View.OnApplyWindowInsetsListener
            public final WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                return MainActivity.lambda$onCreate$0(view, windowInsets);
            }
        });
        TextView instructions = new TextView(this);
        instructions.setTextSize(18.0f);
        instructions.setText("Arrow Game Solver\n\nEnable the overlay in Accessibility settings. Open a straight-arrow game and keep its full board visible. Solve marks one verified clear arrow. Start taps arrows with clear exits. Clear cancels the run and Stop disables the overlay. Recognition works offline. Other games may have different menus or completion screens.");
        content.addView(instructions);
        Button settings = new Button(this);
        settings.setText("Accessibility settings");
        settings.setOnClickListener(new View.OnClickListener() { // from class: com.local.colorflowsolver.MainActivity$$ExternalSyntheticLambda1
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.lambda$onCreate$1(view);
            }
        });
        content.addView(settings);
        scrollView.addView(content);
        setContentView(scrollView);
    }

    static /* synthetic */ WindowInsets lambda$onCreate$0(View view, WindowInsets insets) {
        Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
        return insets;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onCreate$1(View view) {
        startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
    }
}
