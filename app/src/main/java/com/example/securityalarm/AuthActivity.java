package com.example.securityalarm;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

public class AuthActivity extends AppCompatActivity {
    private FirebaseAuth auth;
    private LinearLayout nameField;
    private EditText nameInput;
    private EditText emailInput;
    private EditText passwordInput;
    private MaterialButton submitButton;
    private MaterialButton googleButton;
    private TextView modeButton;
    private TextView formTitle;
    private TextView verificationNote;
    private boolean registering;
    private boolean requestInProgress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        FirebaseUser user = auth.getCurrentUser();
        if (user != null && user.isEmailVerified()) {
            openMain();
            return;
        }
        if (user != null) {
            auth.signOut();
        }
        buildContentView();
    }

    private void buildContentView() {
        int horizontalPadding = dp(22);
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(Color.rgb(242, 245, 251));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(horizontalPadding, dp(26), horizontalPadding, dp(30));
        scrollView.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.MATCH_PARENT));

        LinearLayout brandPanel = new LinearLayout(this);
        brandPanel.setOrientation(LinearLayout.VERTICAL);
        brandPanel.setPadding(dp(22), dp(20), dp(22), dp(22));
        brandPanel.setBackground(roundedGradient(
                Color.rgb(21, 52, 94), Color.rgb(23, 107, 120), dp(24)));
        content.addView(brandPanel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView eyebrow = new TextView(this);
        eyebrow.setText("YOUR HOME  /  SECURITY");
        eyebrow.setTextColor(Color.rgb(222, 237, 255));
        eyebrow.setTextSize(11);
        eyebrow.setLetterSpacing(0.08f);
        eyebrow.setTypeface(null, Typeface.BOLD);
        brandPanel.addView(eyebrow);

        TextView brandTitle = new TextView(this);
        brandTitle.setText("Security,\nsimplified.");
        brandTitle.setTextColor(Color.WHITE);
        brandTitle.setTextSize(29);
        brandTitle.setLineSpacing(dp(1), 1f);
        brandTitle.setTypeface(null, Typeface.BOLD);
        addTopMargin(brandPanel, brandTitle, 13);

        TextView brandSubtitle = new TextView(this);
        brandSubtitle.setText("One clear view of your home's protection.");
        brandSubtitle.setTextColor(Color.rgb(231, 241, 255));
        brandSubtitle.setTextSize(14);
        addTopMargin(brandPanel, brandSubtitle, 5);

        MaterialCardView formCard = new MaterialCardView(this);
        formCard.setCardBackgroundColor(Color.WHITE);
        formCard.setRadius(dp(22));
        formCard.setCardElevation(dp(3));
        formCard.setStrokeWidth(dp(1));
        formCard.setStrokeColor(Color.rgb(225, 232, 241));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(18);
        content.addView(formCard, cardParams);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(20), dp(20), dp(18));
        formCard.addView(form);

        formTitle = new TextView(this);
        formTitle.setTextColor(Color.rgb(21, 36, 58));
        formTitle.setTextSize(22);
        formTitle.setTypeface(null, Typeface.BOLD);
        form.addView(formTitle);

        TextView formSubtitle = new TextView(this);
        formSubtitle.setText("Use your Google account or email address.");
        formSubtitle.setTextColor(Color.rgb(83, 100, 122));
        formSubtitle.setTextSize(13);
        addTopMargin(form, formSubtitle, 4);

        googleButton = new MaterialButton(this);
        googleButton.setText("Continue with Google");
        googleButton.setAllCaps(false);
        googleButton.setTextSize(15);
        googleButton.setTypeface(null, Typeface.BOLD);
        googleButton.setTextColor(Color.rgb(52, 64, 84));
        googleButton.setIconResource(com.google.android.gms.base.R.drawable.googleg_standard_color_18);
        googleButton.setIconTint(null);
        googleButton.setIconPadding(dp(10));
        googleButton.setBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
        googleButton.setStrokeColor(ColorStateList.valueOf(Color.rgb(225, 232, 241)));
        googleButton.setStrokeWidth(dp(1));
        googleButton.setCornerRadius(dp(14));
        LinearLayout.LayoutParams googleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        googleParams.topMargin = dp(18);
        form.addView(googleButton, googleParams);
        googleButton.setOnClickListener(view -> signInWithGoogle());

        LinearLayout separator = new LinearLayout(this);
        separator.setGravity(Gravity.CENTER_VERTICAL);
        separator.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
        separatorParams.topMargin = dp(7);
        form.addView(separator, separatorParams);
        addSeparatorLine(separator);
        TextView orLabel = new TextView(this);
        orLabel.setText("OR EMAIL");
        orLabel.setTextColor(Color.rgb(137, 148, 165));
        orLabel.setTextSize(10);
        orLabel.setLetterSpacing(0.08f);
        orLabel.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams orParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        orParams.setMargins(dp(12), 0, dp(12), 0);
        separator.addView(orLabel, orParams);
        addSeparatorLine(separator);

        nameField = createField(form, "Full name", "Enter your name",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 12);
        nameInput = (EditText) nameField.getTag();

        LinearLayout emailField = createField(form, "Email address", "you@example.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 8);
        emailInput = (EditText) emailField.getTag();

        LinearLayout passwordField = createField(form, "Password", "At least 6 characters",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 8);
        passwordInput = (EditText) passwordField.getTag();

        submitButton = new MaterialButton(this);
        submitButton.setText("Sign in");
        submitButton.setAllCaps(false);
        submitButton.setTextSize(15);
        submitButton.setTypeface(null, Typeface.BOLD);
        submitButton.setCornerRadius(dp(14));
        LinearLayout.LayoutParams submitParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        submitParams.topMargin = dp(18);
        form.addView(submitButton, submitParams);
        submitButton.setOnClickListener(view -> submit());

        TextView forgotPassword = new TextView(this);
        forgotPassword.setText("Forgot password?");
        forgotPassword.setTextColor(Color.rgb(40, 105, 232));
        forgotPassword.setTextSize(13);
        forgotPassword.setGravity(Gravity.CENTER);
        forgotPassword.setPadding(0, dp(13), 0, dp(4));
        form.addView(forgotPassword);
        forgotPassword.setOnClickListener(view -> sendPasswordReset());

        modeButton = new TextView(this);
        modeButton.setTextColor(Color.rgb(40, 105, 232));
        modeButton.setTextSize(14);
        modeButton.setGravity(Gravity.CENTER);
        modeButton.setPadding(0, dp(16), 0, dp(8));
        form.addView(modeButton);
        modeButton.setOnClickListener(view -> setRegistering(!registering));

        verificationNote = new TextView(this);
        verificationNote.setText("New accounts must verify their email using a link before signing in.");
        verificationNote.setTextColor(Color.rgb(83, 100, 122));
        verificationNote.setTextSize(13);
        verificationNote.setGravity(Gravity.CENTER);
        verificationNote.setLineSpacing(dp(2), 1f);
        form.addView(verificationNote);

        TextView privacyNote = new TextView(this);
        privacyNote.setText("Your account details are protected and used only to manage access.");
        privacyNote.setTextColor(Color.rgb(132, 146, 165));
        privacyNote.setTextSize(12);
        privacyNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        privacyParams.topMargin = dp(16);
        content.addView(privacyNote, privacyParams);

        setContentView(scrollView);
        scrollView.setAlpha(0f);
        scrollView.setTranslationY(dp(10));
        scrollView.animate().alpha(1f).translationY(0f).setDuration(280L).start();
        setRegistering(false);
    }

    private GradientDrawable roundedGradient(int startColor, int endColor, int radius) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{startColor, endColor});
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private void addSeparatorLine(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(Color.rgb(225, 232, 241));
        parent.addView(line, new LinearLayout.LayoutParams(0, dp(1), 1f));
    }

    private LinearLayout createField(LinearLayout parent, String label, String hint,
                                     int inputType, int topMarginDp) {
        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.VERTICAL);
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextColor(Color.rgb(52, 68, 91));
        labelView.setTextSize(14);
        labelView.setTypeface(null, android.graphics.Typeface.BOLD);
        field.addView(labelView);

        EditText input = new EditText(this);
        input.setHint(hint);
        input.setHintTextColor(Color.rgb(132, 146, 165));
        input.setTextColor(Color.rgb(21, 36, 58));
        input.setTextSize(16);
        input.setInputType(inputType);
        input.setSingleLine(true);
        input.setMinHeight(dp(52));
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setBackgroundTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                new int[]{Color.rgb(40, 105, 232), Color.rgb(132, 146, 165)}));
        field.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        field.setTag(input);
        addTopMargin(parent, field, topMarginDp);
        return field;
    }

    private void addTopMargin(LinearLayout parent, View view, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginDp);
        parent.addView(view, params);
    }

    private void setRegistering(boolean value) {
        registering = value;
        nameField.setVisibility(value ? View.VISIBLE : View.GONE);
        formTitle.setText(value ? "Create your account" : "Welcome back");
        submitButton.setText(value ? "Create account" : "Sign in");
        modeButton.setText(value
                ? "Already have an account? Sign in"
                : "New here? Create an account");
        verificationNote.setVisibility(value ? View.VISIBLE : View.GONE);
        googleButton.setEnabled(!requestInProgress);
        submitButton.setEnabled(!requestInProgress);
    }

    private void signInWithGoogle() {
        int resourceId = getResources().getIdentifier(
                "default_web_client_id", "string", getPackageName());
        if (resourceId == 0) {
            showMessage("Google sign-in setup needed",
                    "Google sign-in is unavailable right now. You can continue with your email address or try again later.");
            return;
        }
        String serverClientId = getString(resourceId);
        if (TextUtils.isEmpty(serverClientId)) {
            showMessage("Google sign-in setup needed",
                    "Google sign-in is unavailable right now. You can continue with your email address or try again later.");
            return;
        }

        requestInProgress = true;
        setBusy(true);
        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setServerClientId(serverClientId)
                .setFilterByAuthorizedAccounts(false)
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();
        Executor mainExecutor = ContextCompat.getMainExecutor(this);
        CredentialManager.create(this).getCredentialAsync(
                this,
                request,
                null,
                mainExecutor,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        Credential credential = response.getCredential();
                        if (!(credential instanceof CustomCredential)
                                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                                .equals(credential.getType())) {
                            requestInProgress = false;
                            setBusy(false);
                            showMessage("Google sign-in failed",
                                    "Google returned an unsupported sign-in credential.");
                            return;
                        }
                        GoogleIdTokenCredential googleCredential =
                                GoogleIdTokenCredential.createFrom(credential.getData());
                        firebaseSignInWithGoogleToken(googleCredential);
                    }

                    @Override
                    public void onError(GetCredentialException exception) {
                        requestInProgress = false;
                        setBusy(false);
                        showMessage("Google sign-in failed", errorMessage(exception));
                    }
                });
    }

    private void firebaseSignInWithGoogleToken(GoogleIdTokenCredential googleCredential) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(
                        googleCredential.getIdToken(), null))
                .addOnCompleteListener(this, task -> {
                    requestInProgress = false;
                    setBusy(false);
                    if (!task.isSuccessful()) {
                        showMessage("Google sign-in failed", errorMessage(task.getException()));
                        return;
                    }
                    FirebaseUser user = auth.getCurrentUser();
                    if (user == null) {
                        auth.signOut();
                        showMessage("Google sign-in failed",
                                "We could not verify your account. Please try again.");
                        return;
                    }
                    if (!user.isEmailVerified()) {
                        auth.signOut();
                        showMessage("Google sign-in failed",
                                "Google did not return a verified email address for this account.");
                        return;
                    }
                    if (googleCredential.getDisplayName() != null) {
                        nameInput.setText(googleCredential.getDisplayName());
                    }
                    saveProfileAndOpenMain(user,
                            user.getEmail() == null ? googleCredential.getEmail() : user.getEmail());
                });
    }

    private void sendPasswordReset() {
        String email = textOf(emailInput).trim();
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.setError("Enter your email address first");
            emailInput.requestFocus();
            return;
        }
        requestInProgress = true;
        setBusy(true);
        auth.sendPasswordResetEmail(email).addOnCompleteListener(this, task -> {
            requestInProgress = false;
            setBusy(false);
            showMessage(task.isSuccessful() ? "Check your email" : "Could not reset password",
                    task.isSuccessful()
                            ? "If an account exists for " + email
                            + ", a password reset link has been sent."
                            : errorMessage(task.getException()));
        });
    }

    private void submit() {
        String email = textOf(emailInput).trim();
        String password = textOf(passwordInput);
        String name = textOf(nameInput).trim();
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.setError("Enter a valid email address");
            return;
        }
        if (password.length() < 6) {
            passwordInput.setError("Use at least 6 characters");
            return;
        }
        if (registering && TextUtils.isEmpty(name)) {
            nameInput.setError("Enter your name");
            return;
        }

        setBusy(true);
        if (registering) {
            createAccount(name, email, password);
        } else {
            signIn(email, password);
        }
    }

    private void createAccount(String name, String email, String password) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {
                    if (!task.isSuccessful()) {
                        finishRequest("Could not create account: " + errorMessage(task.getException()));
                        return;
                    }
                    FirebaseUser user = auth.getCurrentUser();
                    if (user == null) {
                        auth.signOut();
                        finishRequest("Your account was created, but we could not complete sign-up. Please sign in.");
                        return;
                    }
                    user.sendEmailVerification().addOnCompleteListener(this, emailTask -> {
                        auth.signOut();
                        setBusy(false);
                        if (!emailTask.isSuccessful()) {
                            showMessage("Account created",
                                    "We could not send the verification link. Sign in with this email and password to request another link.");
                            setRegistering(false);
                            return;
                        }
                        setRegistering(false);
                        showMessage("Check your email",
                                "A verification link was sent to " + email
                                        + ". Verify your email, then sign in.");
                    });
                });
    }

    private void signIn(String email, String password) {
        auth.signInWithEmailAndPassword(email, password).addOnCompleteListener(this, task -> {
            if (!task.isSuccessful()) {
                finishRequest("Could not sign in: " + errorMessage(task.getException()));
                return;
            }
            FirebaseUser user = auth.getCurrentUser();
            if (user == null) {
                auth.signOut();
                finishRequest("We could not verify your account. Please try again.");
                return;
            }
            if (!user.isEmailVerified()) {
                user.sendEmailVerification().addOnCompleteListener(this, emailTask -> {
                    auth.signOut();
                    setBusy(false);
                    String message = emailTask.isSuccessful()
                            ? "Your email is not verified. We sent a verification link; verify it and sign in again."
                            : "Your email is not verified and we could not send a new link: "
                                    + errorMessage(emailTask.getException());
                    showMessage("Verify your email", message);
                });
                return;
            }
            saveProfileAndOpenMain(user, email);
        });
    }

    private void saveProfileAndOpenMain(FirebaseUser user, String email) {
        String name = textOf(nameInput).trim();
        Map<String, Object> firestoreProfile = new HashMap<>();
        firestoreProfile.put("email", email);
        firestoreProfile.put("emailVerified", user.isEmailVerified());
        firestoreProfile.put("updatedAt", FieldValue.serverTimestamp());
        if (!TextUtils.isEmpty(name)) {
            firestoreProfile.put("name", name);
        }
        FirebaseFirestore.getInstance()
                .collection("users")
                .document(user.getUid())
                .set(firestoreProfile, com.google.firebase.firestore.SetOptions.merge())
                .addOnFailureListener(exception -> showProfileSaveError("Firestore", exception));

        Map<String, Object> realtimeProfile = new HashMap<>();
        realtimeProfile.put("email", email);
        realtimeProfile.put("emailVerified", user.isEmailVerified());
        realtimeProfile.put("updatedAt", ServerValue.TIMESTAMP);
        if (!TextUtils.isEmpty(name)) {
            realtimeProfile.put("name", name);
        }
        DatabaseReference profileReference = FirebaseDatabase
                .getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                .getReference("users")
                .child(user.getUid());
        profileReference.updateChildren(realtimeProfile)
                .addOnFailureListener(exception ->
                        showProfileSaveError("Realtime Database", exception));
        openMain();
    }

    private void showProfileSaveError(String database, Exception exception) {
        android.util.Log.e("SecurityAlarm", "Could not save " + database + " profile", exception);
        Toast.makeText(getApplicationContext(),
                "Signed in, but some profile details could not sync. Try again later.",
                Toast.LENGTH_LONG).show();
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private void finishRequest(String message) {
        setBusy(false);
        showMessage("Security Alarm", message);
    }

    private void setBusy(boolean busy) {
        requestInProgress = busy;
        submitButton.setEnabled(!busy);
        googleButton.setEnabled(!busy);
        modeButton.setEnabled(!busy);
        submitButton.setText(busy ? "Please wait…" : registering ? "Create account" : "Sign in");
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private String errorMessage(Exception exception) {
        if (exception instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) exception).getErrorCode();
            if ("ERROR_INVALID_EMAIL".equals(code)) {
                return "Enter a valid email address.";
            }
            if ("ERROR_USER_NOT_FOUND".equals(code)
                    || "ERROR_WRONG_PASSWORD".equals(code)
                    || "ERROR_INVALID_CREDENTIAL".equals(code)) {
                return "Email or password is incorrect.";
            }
            if ("ERROR_EMAIL_ALREADY_IN_USE".equals(code)) {
                return "An account already uses this email. Sign in or reset your password.";
            }
            if ("ERROR_WEAK_PASSWORD".equals(code)) {
                return "Choose a stronger password with at least 6 characters.";
            }
            if ("ERROR_TOO_MANY_REQUESTS".equals(code)) {
                return "Too many attempts. Wait a little and try again.";
            }
            if ("ERROR_NETWORK_REQUEST_FAILED".equals(code)) {
                return "Connection unavailable. Check your internet and try again.";
            }
            if ("ERROR_OPERATION_NOT_ALLOWED".equals(code)) {
                return "This sign-in method is temporarily unavailable.";
            }
        }
        return "We could not complete that request. Check your details and try again.";
    }

    private String textOf(EditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
