package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.Locale;

/**
 * Sign in with a link code (no typing on the TV), with email/password fallback via Stremio's API,
 * or continue offline straight to Downloads / Local files.
 */
public final class SignInActivity extends Activity {
    private static final long CHECK_EVERY = 3000, CODE_LIFETIME = 10 * 60 * 1000;
    private TextView status, linkPrefix, codeBadge;
    private ImageView qr;
    private TextView againBtn, emailBtn, offlineBtn;
    private String code;
    private long codeTime;
    /** Real expiry from link.stremio.com if provided, else 0 (no countdown invented). */
    private long expiresAtMs;
    private boolean visible;
    private final Runnable check = this::check;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Ui.dp(this, 56);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(pad, Ui.dp(this, 40), pad, Ui.dp(this, 40));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.BG2, Ui.BG}));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);

        // App branding
        TextView brand = Ui.text(this, Ui.META, Ui.ACCENT, true, 1);
        brand.setText("STREMIO PLUS LITE");
        brand.setLetterSpacing(0.12f);
        left.addView(brand);

        TextView title = Ui.text(this, 34, Ui.FOCUS, true, 2);
        title.setText("Sign in to Stremio");
        title.setPadding(0, Ui.dp(this, 6), 0, 0);
        left.addView(title);

        TextView steps = Ui.text(this, 17, Ui.TEXT_DIM, false, 2);
        steps.setLineSpacing(0, 1.25f);
        steps.setText("1. Scan the QR code with your phone, or open this link:");
        steps.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        left.addView(steps);

        // Link URL + prominent 34sp spaced code badge
        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        linkPrefix = Ui.text(this, 20, Ui.TEXT, false, 1);
        codeRow.addView(linkPrefix);

        codeBadge = Ui.text(this, 34, Ui.FOCUS, true, 1);
        codeBadge.setLetterSpacing(0.22f);
        codeBadge.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        codeBadge.setBackground(Ui.panel(this, Ui.SURFACE, Ui.RADIUS));
        codeBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-2, -2);
        cbp.leftMargin = Ui.dp(this, 10);
        codeRow.addView(codeBadge, cbp);
        left.addView(codeRow);

        TextView rest = Ui.text(this, 17, Ui.TEXT_DIM, false, 0);
        rest.setLineSpacing(0, 1.25f);
        rest.setText("2. Sign in to Stremio there, or create an account.\n3. This screen signs in automatically.");
        rest.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        left.addView(rest);

        status = Ui.text(this, 15, Ui.TEXT_DIM, false, 2);
        left.addView(status);

        // Always-available interactive actions
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        againBtn = Ui.button(this, "New code", R.drawable.ic_rotate_ccw, true);
        emailBtn = Ui.button(this, "Use email", R.drawable.ic_mail, false);
        offlineBtn = Ui.button(this, "Continue offline", R.drawable.ic_download, false);
        Ui.onOk(againBtn, this::newCode);
        Ui.onOk(emailBtn, this::signInWithEmail);
        Ui.onOk(offlineBtn, this::continueOffline);
        actions.addView(againBtn);
        addActionButton(actions, emailBtn);
        addActionButton(actions, offlineBtn);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.topMargin = Ui.dp(this, 18);
        left.addView(actions, ap);

        // 3-icon feature callouts
        LinearLayout callouts = new LinearLayout(this);
        callouts.setOrientation(LinearLayout.HORIZONTAL);
        callouts.setGravity(Gravity.CENTER_VERTICAL);
        callouts.addView(callout(R.drawable.ic_zap, "Fast on TV"));
        addCalloutGap(callouts, callout(R.drawable.ic_download, "Offline downloads"));
        addCalloutGap(callouts, callout(R.drawable.ic_rows_3, "Custom Home rows"));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = Ui.dp(this, 24);
        left.addView(callouts, cp);

        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        // 44 dp gap before QR box
        qr = new ImageView(this);
        qr.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, Ui.RADIUS + 2), 0, 0));
        int q = Ui.dp(this, 260);
        qr.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(q, q);
        qp.leftMargin = Ui.dp(this, 44);
        root.addView(qr, qp);

        setContentView(root);
        againBtn.requestFocus();
        newCode();
    }

    private void addActionButton(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 10);
        row.addView(v, lp);
    }

    private View callout(int iconRes, String label) {
        TextView t = Ui.text(this, Ui.SMALL + 1, Ui.TEXT_DIM, false, 1);
        t.setText(label);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawablesRelative(Ui.icon(this, iconRes, 15, Ui.TEXT_DIM), null, null, null);
        t.setCompoundDrawablePadding(Ui.dp(this, 6));
        return t;
    }

    private void addCalloutGap(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 20);
        row.addView(v, lp);
    }

    @Override protected void onStart() { super.onStart(); visible = true; if (code != null) schedule(); }
    @Override protected void onStop() { super.onStop(); visible = false; App.cancel(check); }

    private void newCode() {
        App.cancel(check);
        code = null;
        expiresAtMs = 0;
        codeBadge.setVisibility(View.GONE);
        linkPrefix.setText("");
        status.setText("Getting a code…");
        App.io().execute(() -> {
            try {
                Account.LinkCode c = Account.newCode();
                App.main(() -> { if (!isFinishing()) show(c); });
            } catch (Exception e) {
                App.main(() -> { if (!isFinishing()) failed("Couldn't get a code. Check the TV's internet connection."); });
            }
        });
    }

    private void show(Account.LinkCode c) {
        code = c.code;
        codeTime = SystemClock.uptimeMillis();
        expiresAtMs = c.expiresAtMs;
        String start = c.link.endsWith(c.code)
            ? c.link.substring(0, c.link.length() - c.code.length())
            : c.link;
        linkPrefix.setText(start);
        codeBadge.setText(c.code);
        codeBadge.setVisibility(View.VISIBLE);
        Images.load(qr, c.qrUrl, Ui.dp(this, 236));
        updateWaitingStatus();
        if (visible) schedule();
    }

    private void updateWaitingStatus() {
        if (expiresAtMs > 0) {
            long remSec = Math.max(0, (expiresAtMs - System.currentTimeMillis()) / 1000);
            if (remSec <= 0) { failed("The code has expired."); return; }
            long m = remSec / 60, s = remSec % 60;
            status.setText(String.format(Locale.US, "Waiting for you to sign in… · %d:%02d left", m, s));
        } else {
            status.setText("Waiting for you to sign in…");
        }
    }

    private void schedule() { App.cancel(check); App.mainDelayed(check, CHECK_EVERY); }

    private void check() {
        if ((expiresAtMs > 0 && System.currentTimeMillis() >= expiresAtMs)
            || (expiresAtMs == 0 && SystemClock.uptimeMillis() - codeTime > CODE_LIFETIME)) {
            failed("The code has expired.");
            return;
        }
        updateWaitingStatus();
        String c = code;
        App.io().execute(() -> {
            String key = null;
            try { key = Account.check(c); } catch (Exception ignored) { }
            String found = key;
            App.main(() -> {
                if (isFinishing() || !c.equals(code)) return;
                if (found == null) { if (visible) schedule(); return; }
                finishSignIn(found, null);
            });
        });
    }

    private void signInWithEmail() {
        Choice.text(this, "Sign in with email", "Enter your Stremio account email.", "",
            "Email address", "Next", false,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, null, email -> {
                Choice.text(this, "Password", "Enter the password for " + email + ".", "",
                    "Password", "Sign in", false,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, null, password -> submitEmailLogin(email, password));
            });
    }

    private void submitEmailLogin(String email, String password) {
        App.cancel(check);
        status.setText("Signing in…");
        App.io().execute(() -> {
            try {
                Api.LoginResult res = Api.login(email, password);
                App.main(() -> {
                    if (isFinishing()) return;
                    finishSignIn(res.authKey, res.email != null ? res.email : email);
                });
            } catch (Exception e) {
                App.main(() -> {
                    if (isFinishing()) return;
                    status.setText("Sign-in failed. Check your email and password, or use the code.");
                    if (code != null && visible) schedule();
                });
            }
        });
    }

    private void finishSignIn(String authKey, String email) {
        Account.save(authKey);
        if (email != null && !email.isEmpty()) Account.setCachedEmail(email);
        startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    private void continueOffline() {
        App.cancel(check);
        startActivity(new Intent(this, BrowseActivity.class).putExtra(BrowseActivity.MODE, BrowseActivity.LIBRARY));
        finish();
    }

    private void failed(String message) {
        code = null;
        expiresAtMs = 0;
        status.setText(message);
        againBtn.requestFocus();
    }
}
