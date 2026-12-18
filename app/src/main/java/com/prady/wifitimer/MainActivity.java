package com.prady.wifitimer;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.PopupMenu;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.prady.wifitimer.core.Backend;
import com.prady.wifitimer.core.Radio;
import com.prady.wifitimer.core.RadioController;
import com.prady.wifitimer.data.ScheduleStore;
import com.prady.wifitimer.model.RadioEvent;
import com.prady.wifitimer.model.TimeUtil;
import com.prady.wifitimer.widget.CircularTimerView;
import com.prady.wifitimer.widget.PillSwitch;
import com.prady.wifitimer.widget.PressScale;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends ThemedActivity {

    private static final String ACTION_TILE_PREFS =
            "android.service.quicksettings.action.QS_TILE_PREFERENCES";

    private static final int[] TAB_LABELS = {
            R.string.tab_wifi, R.string.tab_bluetooth, R.string.tab_data, R.string.tab_location
    };

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Radio, View> pages = new EnumMap<>(Radio.class);
    private final Map<Radio, Boolean> liveStates = new EnumMap<>(Radio.class);
    private final List<TextView> tabViews = new ArrayList<>();

    private ScheduleStore store;

    private MaterialToolbar toolbar;
    private View addButton;
    private MaterialCardView timerCard;
    private TextView timerTitle;
    private View statusCard;
    private TextView statusTitle;
    private TextView statusSub;
    private TextView timerSub;
    private MaterialButton timerStart;
    private MaterialButton timerCancel;
    private MaterialButton timerTargets;
    private View timerButtons;
    private CircularTimerView timerDial;
    private ViewPager actionPager;
    private ActionPagerAdapter actionAdapter;
    private int currentTab;

    private Backend.Mode mode = Backend.Mode.NONE;
    private boolean dialWasCounting;
    private boolean timerUiBound;
    private boolean timerUiActive;
    private int pendingStartMinutes = -1;
    private boolean timerSetupFlow;
    private String currentTheme;
    private String currentPalette;

    // User hex palette (Vivid-style theme only), applied view by view.
    private boolean custom;
    private int cBg;
    private int cInk;
    private int cCard;
    private int cAccent;
    private int cSoft;
    private int cQuiet;
    private int cOutline;
    private int selectedTab;

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            updateTimer();
            if (TimerManager.isActive(MainActivity.this)) {
                main.postDelayed(this, 1000);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        currentTheme = ThemeManager.current(this);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        addButton = findViewById(R.id.addButton);
        addButton.setOnClickListener(view -> openEventDialog(Radio.values()[currentTab], null));
        PressScale.attach(addButton, 0.92f);
        bindTitleMenu(toolbar);

        store = ScheduleStore.get(this);

        statusCard = findViewById(R.id.statusCard);
        statusTitle = findViewById(R.id.statusTitle);
        statusSub = findViewById(R.id.statusSub);
        timerSub = findViewById(R.id.timerSub);
        timerStart = findViewById(R.id.timerStart);
        timerCancel = findViewById(R.id.timerCancel);
        timerTargets = findViewById(R.id.timerTargets);
        timerButtons = findViewById(R.id.timerButtons);
        timerDial = findViewById(R.id.timerDial);
        timerCard = findViewById(R.id.timerCard);
        timerTitle = findViewById(R.id.timerTitle);
        actionPager = findViewById(R.id.actionPager);
        if (savedInstanceState != null) currentTab = savedInstanceState.getInt("tab", 0);

        statusCard.setOnClickListener(view -> startActivity(new Intent(this, SetupActivity.class)));
        PressScale.attach(statusCard, 0.985f);
        PressScale.attach(timerStart, 0.97f);
        PressScale.attach(timerCancel, 0.97f);

        // Sleep timer: the dial turns the chosen radios off together when the
        // countdown reaches zero.
        timerDial.setMaxMinutes(store.dialMaxMinutes());
        timerDial.setMinutes(store.lastTimerMinutes());
        updateTimerTargetsLabel();
        timerStart.setOnClickListener(view -> requestStart(timerDial.getMinutes()));
        // The big number in the dial opens the custom duration dialog.
        timerDial.setOnCenterTapListener(this::customTimer);
        timerTargets.setOnClickListener(view -> showTimerTargetsDialog(false));
        timerCancel.setOnClickListener(view -> {
            TimerManager.cancel(this);
            updateTimer();
            main.removeCallbacks(countdownTick);
            Toast.makeText(this, R.string.timer_cancelled, Toast.LENGTH_SHORT).show();
        });

        actionAdapter = new ActionPagerAdapter();
        actionPager.setAdapter(actionAdapter);
        actionPager.setOffscreenPageLimit(3);
        actionPager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageSelected(int position) {
                currentTab = position;
                styleTabs(position);
                fitPagerHeight();
            }
        });
        buildTabs(findViewById(R.id.actionTabs));
        actionPager.setCurrentItem(currentTab, false);
        styleTabs(currentTab);
        actionPager.post(this::fitPagerHeight);
        applyCustomColors();
        currentPalette = paletteSignature();

        if (getIntent() != null && ACTION_TILE_PREFS.equals(getIntent().getAction())) {
            openTimerSetup();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && ACTION_TILE_PREFS.equals(intent.getAction())) {
            openTimerSetup();
        }
    }

    /** Quick Settings long press: choose the time, then what the timer should do. */
    private void openTimerSetup() {
        timerSetupFlow = true;
        timerDial.post(this::customTimer);
    }

    /** Shrinks the pager to the visible page so the whole sheet scrolls tightly. */
    private void fitPagerHeight() {
        if (actionPager == null || actionPager.getWidth() == 0) return;
        View page = pages.get(Radio.values()[currentTab]);
        if (page == null) return;
        page.measure(
                View.MeasureSpec.makeMeasureSpec(actionPager.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        ViewGroup.LayoutParams lp = actionPager.getLayoutParams();
        if (lp.height != page.getMeasuredHeight()) {
            lp.height = page.getMeasuredHeight();
            actionPager.setLayoutParams(lp);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putInt("tab", currentTab);
        super.onSaveInstanceState(outState);
    }

    /**
     * Tab pills keep their label proportions but stretch to the same width as
     * the timer card: first pill flush left, last flush right, 4dp gaps.
     */
    private void buildTabs(LinearLayout tabs) {
        float density = getResources().getDisplayMetrics().density;
        int height = Math.round(density * 46f);
        tabViews.clear();
        tabs.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < TAB_LABELS.length; i++) {
            final int position = i;
            TextView tab = (TextView) inflater.inflate(R.layout.tab_action, tabs, false);
            tab.setText(TAB_LABELS[i]);
            tab.setOnClickListener(view -> actionPager.setCurrentItem(position, true));
            // Natural width becomes the weight, so wider labels stay wider.
            tab.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, height, Math.max(1, tab.getMeasuredWidth()));
            if (i > 0) lp.setMarginStart(Math.round(density * 4f));
            tabs.addView(tab, lp);
            tabViews.add(tab);
        }
    }

    /** Pill highlight and label colours for the active tab. */
    private void styleTabs(int selected) {
        selectedTab = selected;
        int selectedColor;
        int normalColor;
        if (custom) {
            selectedColor = contrastOn(cInk);
            normalColor = cQuiet;
        } else {
            selectedColor = color(com.google.android.material.R.attr.colorOnPrimary);
            normalColor = MaterialColors.getColor(findViewById(R.id.actionTabs), R.attr.rsTabText);
        }
        for (int i = 0; i < tabViews.size(); i++) {
            TextView label = tabViews.get(i);
            boolean isSelected = i == selected;
            if (custom) {
                label.setBackground(isSelected ? shape(cInk, 23f) : shape(cSoft, 23f));
            } else {
                label.setBackgroundResource(isSelected
                        ? R.drawable.bg_tab_indicator : R.drawable.bg_tab_unselected);
            }
            label.setTextColor(isSelected ? selectedColor : normalColor);
            label.setSelected(isSelected);
        }
    }

    // ------------------------------------------------------- custom palette

    /** Repaints the home screen with the user's four hex colours when set. */
    private void applyCustomColors() {
        custom = CustomColors.enabled(this);
        if (!custom) return;
        cBg = CustomColors.bg(this);
        cInk = CustomColors.ink(this);
        cCard = CustomColors.card(this);
        cAccent = CustomColors.accent(this);
        cSoft = CustomColors.blend(cBg, cInk, 0.10f);
        cQuiet = CustomColors.blend(cBg, cInk, 0.62f);
        cOutline = CustomColors.blend(cBg, cInk, 0.22f);

        getWindow().setStatusBarColor(cBg);
        getWindow().setNavigationBarColor(cBg);
        getWindow().setBackgroundDrawable(new ColorDrawable(cBg));
        findViewById(R.id.mainRoot).setBackgroundColor(cBg);

        toolbar.setBackgroundColor(cBg);
        toolbar.setTitleTextColor(cInk);
        addButton.setBackground(circle(cSoft));
        ((ImageButton) addButton).setImageTintList(ColorStateList.valueOf(cInk));

        timerCard.setCardBackgroundColor(cCard);
        timerTitle.setTextColor(cInk);
        timerTargets.setTextColor(cInk);
        timerTargets.setRippleColor(ColorStateList.valueOf(cInk));
        timerSub.setTextColor(cInk);
        timerDial.setPalette(cCard, cInk);

        timerStart.setBackgroundTintList(ColorStateList.valueOf(cInk));
        timerStart.setTextColor(cCard);
        timerStart.setIconTint(ColorStateList.valueOf(cCard));
        timerStart.setRippleColor(ColorStateList.valueOf(cCard));
        timerCancel.setTextColor(cInk);
        timerCancel.setRippleColor(ColorStateList.valueOf(cInk));

        ((MaterialCardView) statusCard).setCardBackgroundColor(cSoft);
        statusTitle.setTextColor(cInk);
        statusSub.setTextColor(cInk);
        MaterialButton statusAction = findViewById(R.id.statusAction);
        statusAction.setBackgroundTintList(ColorStateList.valueOf(cAccent));
        statusAction.setTextColor(contrastOn(cAccent));

        styleTabs(selectedTab);
    }

    private String paletteSignature() {
        if (!CustomColors.enabled(this)) return "";
        return CustomColors.bg(this) + ":" + CustomColors.ink(this) + ":"
                + CustomColors.card(this) + ":" + CustomColors.accent(this);
    }

    private Drawable shape(int color, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        return drawable;
    }

    private Drawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    /** Ink or white, whichever reads on top of a given colour. */
    private static int contrastOn(int color) {
        double luminance = 0.299 * Color.red(color)
                + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return luminance > 150 ? 0xFF0C0C0E : 0xFFFFFFFF;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The theme can be changed in Settings; pick it up when coming back.
        if (!currentTheme.equals(ThemeManager.current(this))
                || !currentPalette.equals(paletteSignature())) {
            recreate();
            return;
        }
        // Only reads and redraws. Opening the app never applies scheduled actions.
        refresh();
        main.removeCallbacks(countdownTick);
        main.post(countdownTick);
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(countdownTick);
        super.onPause();
    }

    /** Runs work off the main thread; a failure is logged, never fatal. */
    private void runInBackground(Runnable work) {
        io.execute(() -> {
            try {
                work.run();
            } catch (Throwable error) {
                Log.e("RadioScheduler", "Background task failed", error);
            }
        });
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    // --------------------------------------------------------------- refresh

    private void refresh() {
        updateTimerTargetsLabel();
        updateTimer();
        refreshActionPages();

        runInBackground(() -> {
            Backend.Mode detected = Backend.get().detect(true);
            RadioController controller = new RadioController(this);
            Map<Radio, Boolean> states = new EnumMap<>(Radio.class);
            for (Radio radio : Radio.values()) {
                states.put(radio, controller.read(radio));
            }
            main.post(() -> applyBackend(detected, states));
        });
    }

    private void applyBackend(Backend.Mode detected, Map<Radio, Boolean> states) {
        mode = detected;
        liveStates.clear();
        liveStates.putAll(states);
        // Setup prompt is shown only while privileged access is missing.
        statusCard.setVisibility(detected == Backend.Mode.NONE ? View.VISIBLE : View.GONE);
        if (detected == Backend.Mode.NONE) {
            statusTitle.setText(R.string.status_limited);
            statusSub.setText(R.string.status_limited_sub);
        }
        for (Radio radio : Radio.values()) {
            updateStatePill(radio);
        }
    }

    private void updateStatePill(Radio radio) {
        View page = pages.get(radio);
        if (page == null) return;
        // Soft grey pill with plain ink; the pill colour comes from bg_pill.
        TextView pill = page.findViewById(R.id.pageState);
        int textColor = custom ? cInk
                : color(com.google.android.material.R.attr.colorOnSurface);
        if (radio.needsShellAccess() && mode == Backend.Mode.NONE) {
            pill.setText(R.string.page_state_needs_access);
            if (!custom) {
                textColor = color(com.google.android.material.R.attr.colorOnSurfaceVariant);
            }
        } else {
            Boolean on = liveStates.get(radio);
            if (on == null) {
                pill.setText(R.string.page_state_unknown);
                if (!custom) {
                    textColor = color(com.google.android.material.R.attr.colorOnSurfaceVariant);
                }
            } else {
                pill.setText(on ? R.string.state_on : R.string.state_off);
            }
        }
        pill.setTextColor(textColor);
    }

    private int color(int attr) {
        return MaterialColors.getColor(getWindow().getDecorView(), attr);
    }

    // ----------------------------------------------------------- action pages

    private final class ActionPagerAdapter extends PagerAdapter {

        @Override
        public int getCount() {
            return Radio.values().length;
        }

        @Override
        public boolean isViewFromObject(@NonNull View view, @NonNull Object object) {
            return view == object;
        }

        @NonNull
        @Override
        public Object instantiateItem(@NonNull ViewGroup container, int position) {
            View page = getLayoutInflater().inflate(R.layout.view_action_page, container, false);
            fillActionPage(page, Radio.values()[position]);
            container.addView(page);
            return page;
        }

        @Override
        public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
            container.removeView((View) object);
        }

        @Override
        public int getItemPosition(@NonNull Object object) {
            // Rebuild every page after a save, edit or delete.
            return POSITION_NONE;
        }
    }

    private void refreshActionPages() {
        if (actionAdapter == null) return;
        pages.clear();
        actionAdapter.notifyDataSetChanged();
        actionPager.post(this::fitPagerHeight);
    }

    private void fillActionPage(View page, Radio radio) {
        pages.put(radio, page);

        ImageView icon = page.findViewById(R.id.pageIcon);
        ImageView emptyIcon = page.findViewById(R.id.emptyIcon);
        TextView title = page.findViewById(R.id.pageTitle);
        TextView summary = page.findViewById(R.id.pageSub);
        TextView emptyText = page.findViewById(R.id.actionEmptyText);
        LinearLayout entries = page.findViewById(R.id.actionEntries);
        View empty = page.findViewById(R.id.actionEmpty);

        // The orange-red accent tile and dark glyph come straight from the theme.
        // Tapping it adds a time for this control straight away.
        icon.setImageResource(radio.iconRes);
        icon.setContentDescription(getString(radio.labelRes));
        icon.setOnClickListener(view -> openEventDialog(radio, null, true));
        PressScale.attach(icon, 0.92f);
        title.setText(radio.labelRes);
        emptyText.setText(R.string.control_empty);
        entries.removeAllViews();

        if (custom) {
            icon.setBackground(circle(cAccent));
            icon.setImageTintList(ColorStateList.valueOf(contrastOn(cAccent)));
            title.setTextColor(cInk);
            summary.setTextColor(cQuiet);
            emptyIcon.setBackground(circle(cAccent));
            emptyIcon.setImageTintList(ColorStateList.valueOf(contrastOn(cAccent)));
            ((TextView) page.findViewById(R.id.actionEmptyTitle)).setTextColor(cInk);
            emptyText.setTextColor(cQuiet);
            page.findViewById(R.id.pageState).setBackground(shape(cSoft, 17f));
        }

        List<RadioEvent> events = new ArrayList<>(store.events(radio));
        events.sort((first, second) -> {
            int byTime = Integer.compare(first.minuteOfDay, second.minuteOfDay);
            return byTime != 0 ? byTime : Boolean.compare(second.on, first.on);
        });

        empty.setVisibility(events.isEmpty() ? View.VISIBLE : View.GONE);
        summary.setText(events.isEmpty()
                ? getString(R.string.page_summary_none)
                : getResources().getQuantityString(R.plurals.control_count, events.size(), events.size()));

        LayoutInflater inflater = getLayoutInflater();
        for (RadioEvent event : events) {
            entries.addView(buildEventRow(inflater, entries, event, radio));
        }
        updateStatePill(radio);
    }

    private View buildEventRow(LayoutInflater inflater, ViewGroup parent,
                               RadioEvent event, Radio radio) {
        View row = inflater.inflate(R.layout.item_control_entry, parent, false);
        TextView time = row.findViewById(R.id.entryTime);
        TextView period = row.findViewById(R.id.entryPeriod);
        TextView sub = row.findViewById(R.id.entrySub);
        PillSwitch toggle = row.findViewById(R.id.entrySwitch);

        // "12:00 PM" is drawn as a heavy "12:00" with a small, quiet period.
        String full = TimeUtil.formatTime(event.minuteOfDay);
        int cut = -1;
        for (int i = full.length() - 1; i >= 0; i--) {
            char c = full.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                cut = i;
                break;
            }
        }
        if (cut > 0) {
            time.setText(full.substring(0, cut));
            period.setText(full.substring(cut + 1));
        } else {
            time.setText(full);
            period.setText("");
        }
        sub.setText(getString(R.string.entry_summary,
                TimeUtil.daysSummary(event.daysMask),
                getString(event.on ? R.string.action_on : R.string.action_off)));
        toggle.setChecked(event.enabled);
        styleEntry(row, time, period, sub, toggle, event.enabled);

        toggle.setOnCheckedChangeListener((button, checked) -> {
            event.enabled = checked;
            if (checked) event.since = System.currentTimeMillis();
            store.saveEvent(event);
            store.setLastApplied(System.currentTimeMillis());
            styleEntry(row, time, period, sub, toggle, checked);
            runInBackground(() -> Automation.reschedule(getApplicationContext()));
        });

        // Editing one entry edits only that action: no Leave column for the others.
        row.setOnClickListener(view -> openEventDialog(radio, event, true));
        // Pressing an entry gives a small squeeze; scrolling cancels it cleanly.
        PressScale.attach(row, 0.985f);
        return row;
    }

    private void styleEntry(View row, TextView time, TextView period, TextView sub,
                            PillSwitch toggle, boolean enabled) {
        if (!custom) {
            dimEntry(time, period, sub, enabled);
            return;
        }
        MaterialCardView card = (MaterialCardView) row;
        card.setCardBackgroundColor(cSoft);
        card.setStrokeColor(cOutline);
        time.setTextColor(enabled ? cInk : cQuiet);
        period.setTextColor(cQuiet);
        sub.setTextColor(cQuiet);
        toggle.setPalette(cInk, cCard, cInk, cQuiet, cOutline);
    }

    /** Disabled entries drop to the mockup's cool grey while the switch stays crisp. */
    private void dimEntry(TextView time, TextView period, TextView sub, boolean enabled) {
        View context = time;
        int strong = enabled
                ? MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface)
                : MaterialColors.getColor(context, R.attr.rsEntryDisabled);
        int quiet = enabled
                ? MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant)
                : MaterialColors.getColor(context, R.attr.rsEntryDisabled);
        time.setTextColor(strong);
        period.setTextColor(quiet);
        sub.setTextColor(quiet);
    }

    /**
     * One time and one day set for every control. Each radio has its own
     * On / Off / Leave choice, so a single "Add time" can switch several
     * radios together or just one. Saving creates one entry per chosen radio,
     * so each appears separately in its own tab's list.
     */
    private void openEventDialog(final Radio currentRadio, final RadioEvent existing) {
        openEventDialog(currentRadio, existing, false);
    }

    /**
     * @param single true when opened from one action's icon: only that action is
     *               listed, with its On / Off choice, time and days.
     */
    private void openEventDialog(final Radio currentRadio, final RadioEvent existing,
                                 final boolean single) {
        final boolean editing = existing != null;
        View view = getLayoutInflater().inflate(R.layout.dialog_radio_timer, null);
        MaterialButton timeButton = view.findViewById(R.id.timerTimeButton);
        LinearLayout actions = view.findViewById(R.id.timerActions);
        PressScale.attach(timeButton, 0.97f);

        final int initialMinute = editing ? existing.minuteOfDay : 23 * 60;
        final int initialDays = editing ? existing.daysMask : TimeUtil.ALL_DAYS;
        timeButton.setText(TimeUtil.formatTime(initialMinute));

        final Radio[] radios = single ? new Radio[]{currentRadio} : Radio.values();
        final Map<Radio, RadioGroup> actionGroups = new EnumMap<>(Radio.class);
        LayoutInflater inflater = getLayoutInflater();
        for (Radio radio : radios) {
            View row = inflater.inflate(R.layout.item_event_action_row, actions, false);
            TextView label = row.findViewById(R.id.actionRadioLabel);
            RadioGroup group = row.findViewById(R.id.actionState);
            label.setText(radio.labelRes);
            if (single) {
                View leave = row.findViewById(R.id.actionLeave);
                ((ViewGroup) leave.getParent()).removeView(leave);
            }

            if (editing && radio == existing.radio) {
                group.check(existing.on ? R.id.actionOn : R.id.actionOff);
            } else if (!editing && radio == currentRadio) {
                group.check(R.id.actionOn);
            } else {
                group.check(R.id.actionLeave);
            }
            actionGroups.put(radio, group);
            actions.addView(row);
        }

        final int[] chips = {R.id.dayMon, R.id.dayTue, R.id.dayWed, R.id.dayThu,
                R.id.dayFri, R.id.daySat, R.id.daySun};
        for (int i = 0; i < chips.length; i++) {
            CheckBox chip = view.findViewById(chips[i]);
            chip.setChecked((initialDays & (1 << i)) != 0);
        }

        final int[] picked = {initialMinute};
        timeButton.setOnClickListener(clicked -> {
            MaterialTimePicker picker = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_12H)
                    .setHour(picked[0] / 60)
                    .setMinute(picked[0] % 60)
                    .setTitleText(R.string.timer_time)
                    .build();
            picker.addOnPositiveButtonClickListener(dialog -> {
                picked[0] = picker.getHour() * 60 + picker.getMinute();
                timeButton.setText(TimeUtil.formatTime(picked[0]));
            });
            picker.show(getSupportFragmentManager(), "event-time");
        });

        String title = editing
                ? getString(currentRadio.labelRes) + " · " + getString(R.string.event_edit)
                : single ? getString(currentRadio.labelRes) : getString(R.string.event_new);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null);

        if (editing) {
            builder.setNeutralButton(R.string.remove, (dialog, which) -> {
                store.deleteEvent(existing.id);
                store.setLastApplied(System.currentTimeMillis());
                refreshActionPages();
                runInBackground(() -> Automation.reschedule(getApplicationContext()));
            });
        }

        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(shown ->
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                    int daysMask = 0;
                    for (int i = 0; i < chips.length; i++) {
                        CheckBox chip = view.findViewById(chips[i]);
                        if (chip.isChecked()) daysMask |= 1 << i;
                    }
                    if (daysMask == 0) {
                        Toast.makeText(this, R.string.err_days, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Map<Radio, Integer> chosen = new EnumMap<>(Radio.class);
                    for (Radio radio : radios) {
                        int checked = actionGroups.get(radio).getCheckedRadioButtonId();
                        int state = checked == R.id.actionOn ? 1 : checked == R.id.actionOff ? 0 : -1;
                        if (state >= 0) chosen.put(radio, state);
                    }
                    if (chosen.isEmpty()) {
                        Toast.makeText(this, R.string.err_actions, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    long now = System.currentTimeMillis();
                    if (editing) {
                        Integer own = chosen.remove(existing.radio);
                        if (own == null) {
                            store.deleteEvent(existing.id);
                        } else {
                            existing.minuteOfDay = picked[0];
                            existing.daysMask = daysMask;
                            existing.on = own == 1;
                            existing.enabled = true;
                            existing.since = now;
                            store.saveEvent(existing);
                        }
                    }
                    for (Map.Entry<Radio, Integer> entry : chosen.entrySet()) {
                        RadioEvent event = new RadioEvent();
                        event.radio = entry.getKey();
                        event.on = entry.getValue() == 1;
                        event.minuteOfDay = picked[0];
                        event.daysMask = daysMask;
                        event.enabled = true;
                        event.since = now;
                        store.saveEvent(event);
                    }
                    store.setLastApplied(now);
                    dialog.dismiss();
                    refreshActionPages();
                    runInBackground(() -> Automation.reschedule(getApplicationContext()));
                }));
        dialog.show();
    }

    // ----------------------------------------------------------------- timer

    /** "Turns off all radios" or the chosen subset, e.g. "Turns off Wi-Fi, Bluetooth". */
    private void updateTimerTargetsLabel() {
        String summary = getString(R.string.timer_turns_off, timerTargetSummary(true));
        if (store.timerStopMedia()) {
            summary += " · " + getString(R.string.timer_media_short);
        }
        timerTargets.setText(summary);
    }

    /** "All radios" / "all radios", or the chosen subset's names. */
    private String timerTargetSummary(boolean lowercaseAll) {
        List<Radio> targets = store.timerTargets();
        if (targets.size() == Radio.values().length) {
            return getString(lowercaseAll ? R.string.timer_targets_all_lower : R.string.timer_targets_all);
        }
        StringBuilder names = new StringBuilder();
        for (Radio radio : targets) {
            if (names.length() > 0) names.append(", ");
            names.append(getString(radio.labelRes));
        }
        return names.toString();
    }

    /**
     * Starts a timer, asking which radios to switch off the first time. The
     * answer is remembered and can be changed later with the Turn off button.
     */
    private void requestStart(int minutes) {
        if (minutes <= 0) return;
        if (!store.timerTargetsChosen()) {
            pendingStartMinutes = minutes;
            showTimerTargetsDialog(true);
            return;
        }
        startTimer(minutes);
    }

    private void showTimerTargetsDialog(final boolean startAfter) {
        final Radio[] radios = Radio.values();
        final List<CheckBox> boxes = new ArrayList<>();
        List<Radio> selected = store.timerTargets();

        float density = getResources().getDisplayMetrics().density;
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding((int) (24 * density), (int) (8 * density),
                (int) (24 * density), 0);

        for (Radio radio : radios) {
            com.google.android.material.checkbox.MaterialCheckBox box =
                    new com.google.android.material.checkbox.MaterialCheckBox(this);
            box.setText(radio.labelRes);
            box.setChecked(selected.contains(radio));
            box.setMinHeight((int) (48 * density));
            boxes.add(box);
            list.addView(box);
        }

        // Extra timer action, kept in the same list: pause media, then go home.
        final com.google.android.material.checkbox.MaterialCheckBox mediaBox =
                new com.google.android.material.checkbox.MaterialCheckBox(this);
        mediaBox.setText(R.string.timer_stop_media);
        mediaBox.setChecked(store.timerStopMedia());
        mediaBox.setMinHeight((int) (48 * density));
        list.addView(mediaBox);


        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.timer_targets_title)
                .setView(list)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(shown ->
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
                    List<Radio> picked = new ArrayList<>();
                    for (int i = 0; i < radios.length; i++) {
                        if (boxes.get(i).isChecked()) picked.add(radios[i]);
                    }
                    if (picked.isEmpty()) {
                        Toast.makeText(this, R.string.timer_targets_none, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    store.setTimerTargets(picked);
                    store.setTimerStopMedia(mediaBox.isChecked());
                    updateTimerTargetsLabel();
                    if (TimerManager.isActive(this)) TimerManager.notifyRunning(this);
                    dialog.dismiss();
                    if (startAfter) {
                        int minutes = pendingStartMinutes;
                        pendingStartMinutes = -1;
                        startTimer(minutes);
                    }
                }));
        dialog.show();
    }

    private void startTimer(int minutes) {
        if (minutes <= 0) return;
        TimerManager.start(this, minutes);
        main.removeCallbacks(countdownTick);
        main.post(countdownTick);
        updateTimer();
        Toast.makeText(this, getString(R.string.timer_started, durationLabel(minutes)),
                Toast.LENGTH_SHORT).show();
    }

    private String durationLabel(int minutes) {
        if (minutes % 60 == 0) {
            return getString(R.string.timer_hours_short, minutes / 60);
        }
        return getString(R.string.timer_minutes_short, minutes);
    }

    /** Keeps the home-screen dial, status line and buttons in sync with the alarm. */
    private void updateTimer() {
        long remaining = TimerManager.remaining(this);
        boolean active = remaining > 0;

        if (active) {
            dialWasCounting = true;
            long total = Math.max(60_000L, store.lastTimerMinutes() * 60_000L);
            timerDial.setCountdown(remaining, total);
            timerSub.setText(getString(R.string.timer_running_sub_targets,
                    timerTargetSummary(false),
                    TimeUtil.formatClock(TimerManager.endAt(this))));
            timerStart.setEnabled(false);
            timerTargets.setEnabled(false);
        } else {
            if (dialWasCounting) {
                dialWasCounting = false;
                timerDial.setCountdown(0, 1);
                timerDial.setMinutes(store.lastTimerMinutes());
            }
            // No idle instruction text on the timer; the dial speaks for itself.
            timerStart.setEnabled(true);
            timerTargets.setEnabled(true);
        }

        if (timerUiBound && active == timerUiActive) return;
        boolean animate = timerUiBound;
        timerUiBound = true;
        timerUiActive = active;

        if (active) {
            // Swap the Start/Custom row for the live status line and Cancel button.
            timerButtons.setVisibility(View.GONE);
            timerSub.setVisibility(View.VISIBLE);
            timerCancel.setVisibility(View.VISIBLE);
            if (animate) {
                fadeIn(timerSub, -6f);
                fadeIn(timerCancel, 8f);
            } else {
                settle(timerSub);
                settle(timerCancel);
            }
        } else {
            timerSub.setVisibility(View.GONE);
            timerCancel.setVisibility(View.GONE);
            timerButtons.setVisibility(View.VISIBLE);
            if (animate) {
                fadeIn(timerButtons, 8f);
            } else {
                settle(timerButtons);
            }
        }
    }

    /** Fade and slide a view into place with a strong ease-out. */
    private static void fadeIn(View view, float fromY) {
        view.animate().cancel();
        if (!PressScale.animationsEnabled()) {
            settle(view);
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(fromY);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(PressScale.EASE_OUT)
                .start();
    }

    private static void settle(View view) {
        view.animate().cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
    }

    private void customTimer() {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER);
        row.setPadding(pad, pad, pad, 0);

        NumberPicker hours = new NumberPicker(this);
        hours.setMinValue(0);
        hours.setMaxValue(12);
        hours.setValue(0);

        NumberPicker minutes = new NumberPicker(this);
        minutes.setMinValue(0);
        minutes.setMaxValue(59);
        minutes.setValue(30);
        minutes.setFormatter(value -> String.format(Locale.US, "%02d", value));

        TextView hoursLabel = new TextView(this);
        hoursLabel.setText(R.string.timer_hours_suffix);
        hoursLabel.setPadding((int) (4 * density), 0, (int) (20 * density), 0);

        TextView minutesLabel = new TextView(this);
        minutesLabel.setText(R.string.timer_minutes_suffix);
        minutesLabel.setPadding((int) (4 * density), 0, 0, 0);

        row.addView(hours);
        row.addView(hoursLabel);
        row.addView(minutes);
        row.addView(minutesLabel);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.timer_dialog_title)
                .setView(row)
                .setPositiveButton(R.string.timer_start, (dialog, which) -> {
                    int total = hours.getValue() * 60 + minutes.getValue();
                    if (total <= 0) {
                        Toast.makeText(this, R.string.timer_invalid, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    timerDial.setMinutes(Math.min(timerDial.getMaxMinutes(), total));
                    if (timerSetupFlow) {
                        timerSetupFlow = false;
                        pendingStartMinutes = total;
                        showTimerTargetsDialog(true);
                    } else {
                        requestStart(total);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ----------------------------------------------------------------- menu

    /** The app title is the menu now: tapping it opens Run now / Settings. */
    private void bindTitleMenu(MaterialToolbar toolbar) {
        CharSequence title = toolbar.getTitle();
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof TextView && title != null
                    && title.toString().contentEquals(((TextView) child).getText())) {
                child.setOnClickListener(this::showTitleMenu);
                return;
            }
        }
    }

    private void showTitleMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.inflate(R.menu.title);
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_settings) {
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            }
            if (id == R.id.action_run_now) {
                runNow();
                return true;
            }
            return false;
        });
        popup.show();
    }

    /** Manual "Apply now" from the overflow menu. */
    private void runNow() {
        runInBackground(() -> {
            Automation.applyAndReschedule(getApplicationContext());
            String summary = store.lastRun();
            main.post(() -> Toast.makeText(this, summary, Toast.LENGTH_LONG).show());
        });
    }
}
