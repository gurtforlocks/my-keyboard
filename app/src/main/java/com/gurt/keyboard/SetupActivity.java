package com.gurt.keyboard;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

public class SetupActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 96, 48, 48);
        Button enable = new Button(this);
        enable.setText("1. Turn on My Keyboard");
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        Button pick = new Button(this);
        pick.setText("2. Switch to My Keyboard");
        pick.setOnClickListener(v -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        EditText test = new EditText(this);
        test.setHint("3. Type here to test");
        box.addView(enable);
        box.addView(pick);
        TextView label = new TextView(this);
        SharedPreferences prefs = getSharedPreferences("settings", 0);
        SeekBar height = new SeekBar(this);
        height.setMax(60); // 80% to 140%
        height.setProgress(prefs.getInt("height", 100) - 80);
        label.setText("Keyboard height: " + prefs.getInt("height", 100) + "%");
        label.setPadding(0, 48, 0, 16);
        height.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                label.setText("Keyboard height: " + (value + 80) + "%");
                prefs.edit().putInt("height", value + 80).apply();
            }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
        });
        box.addView(label);
        box.addView(height);
        CheckBox learn = new CheckBox(this);
        learn.setText("Remember the words I type");
        learn.setChecked(prefs.getBoolean("learn", true));
        learn.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("learn", checked).apply());
        box.addView(learn);
        box.addView(test);
        setContentView(box);
    }
}
