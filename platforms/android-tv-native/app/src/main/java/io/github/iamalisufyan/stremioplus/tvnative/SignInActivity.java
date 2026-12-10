package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Html;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

/** Sign in with a code: no typing on the TV. Checks every 3 s for 10 minutes. */
public final class SignInActivity extends Activity {
    private static final long CHECK_EVERY = 3000, CODE_LIFETIME = 10 * 60 * 1000;
    private TextView status, linkText;
    private ImageView qr;
    private TextView again;
    private String code;
    private long codeTime;
    private boolean visible;
    private final Runnable check = this::check;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Ui.dp(this, 64);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Ui.BG);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, 34, Ui.TEXT, true, 2);
        title.setText("Sign in to Stremio");
        left.addView(title);
        TextView steps = Ui.text(this, 18, Ui.TEXT_DIM, false, 0);
        steps.setLineSpacing(0, 1.3f);
        steps.setText("1. Scan the QR code with your phone, or open this link on any device:");
        steps.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 8));
        left.addView(steps);
        linkText = Ui.text(this, 26, Ui.TEXT, false, 1);
        left.addView(linkText);
        TextView rest = Ui.text(this, 18, Ui.TEXT_DIM, false, 0);
        rest.setLineSpacing(0, 1.3f);
        rest.setText("2. Sign in to Stremio there, or create an account.\n3. This screen signs in by itself.");
        rest.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 24));
        left.addView(rest);
        status = Ui.text(this, 16, Ui.TEXT_DIM, false, 2);
        left.addView(status);
        again = Ui.button(this, "New code", R.drawable.ic_rotate_ccw, true);
        again.setVisibility(TextView.GONE);
        Ui.onOk(again, this::newCode);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 16);
        left.addView(again, lp);
        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        qr = new ImageView(this);
        qr.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, Ui.RADIUS), 0, 0));
        int q = Ui.dp(this, 260);
        qr.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        root.addView(qr, new LinearLayout.LayoutParams(q, q));
        setContentView(root);
        newCode();
    }

    @Override protected void onStart() { super.onStart(); visible = true; if (code != null) schedule(); }
    @Override protected void onStop() { super.onStop(); visible = false; App.cancel(check); }

    private void newCode() {
        App.cancel(check);
        again.setVisibility(TextView.GONE);
        status.setText("Getting a code…");
        App.io().execute(() -> {
            try {
                Account.LinkCode c = Account.newCode();
                App.main(() -> show(c));
            } catch (Exception e) {
                App.main(() -> failed("Couldn't get a code. Check the TV's internet connection."));
            }
        });
    }

    private void show(Account.LinkCode c) {
        code = c.code;
        codeTime = SystemClock.uptimeMillis();
        String start = c.link.substring(0, Math.max(0, c.link.length() - c.code.length()));
        linkText.setText(Html.fromHtml(Html.escapeHtml(start) + "<b>" + Html.escapeHtml(c.code) + "</b>", Html.FROM_HTML_MODE_LEGACY));
        Images.load(qr, c.qrUrl, Ui.dp(this, 236));
        status.setText("Waiting for you to sign in…");
        if (visible) schedule();
    }

    private void schedule() { App.cancel(check); App.mainDelayed(check, CHECK_EVERY); }

    private void check() {
        if (SystemClock.uptimeMillis() - codeTime > CODE_LIFETIME) { failed("The code has expired."); return; }
        String c = code;
        App.io().execute(() -> {
            String key = null;
            try { key = Account.check(c); } catch (Exception ignored) { }
            String found = key;
            App.main(() -> {
                if (!c.equals(code)) return;
                if (found == null) { if (visible) schedule(); return; }
                Account.save(found);
                startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            });
        });
    }

    private void failed(String message) {
        code = null;
        status.setText(message);
        again.setVisibility(TextView.VISIBLE);
        again.requestFocus();
    }
}
