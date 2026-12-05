package xyz.zood.george;

import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.text.format.DateFormat;

import java.util.Calendar;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.CompoundButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.core.content.ContextCompat;
import androidx.core.view.GestureDetectorCompat;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import io.pijun.george.L;
import io.pijun.george.service.TimedShareService;
import xyz.zood.george.databinding.FragmentTimedShareBinding;
import xyz.zood.george.time.HoursMinutesSeconds;
import xyz.zood.george.viewmodels.Event;
import xyz.zood.george.viewmodels.MainViewModel;

public class TimedShareFragment extends Fragment {

    private enum Position {
        Hidden,
        Peeking,
        Expanded
    }

    private FragmentTimedShareBinding binding;
    private boolean ignoreNextToggle = false;

    private void editEndTime() {
        Long remaining = viewModel.getTimedShareTimeRemaining().getValue();
        if (remaining == null || remaining <= 0) return;

        showTimeEditor(requireContext(), System.currentTimeMillis() + remaining, false, (end, selectedDuration) -> {
            TimedShareService service = TimedShareService.get();
            long duration = end - System.currentTimeMillis();
            if (service != null && duration > 0) service.updateDuration(duration);
        });
    }

    static void showTimeEditor(Context context, long initialEnd, boolean startsInDurationMode, ShareTimeAction onSave) {
        showTimeEditor(context, initialEnd, startsInDurationMode, null, onSave);
    }

    /** A retention duration starts when live sharing ends. Zero means no retention. */
    static void showTimeEditor(Context context, long initialEnd, boolean startsInDurationMode,
                               Long startsAt, ShareTimeAction onSave) {
        var editor = LayoutInflater.from(context).inflate(R.layout.dialog_share_time, null);
        var modes = (com.google.android.material.button.MaterialButtonToggleGroup) editor.findViewById(R.id.share_time_modes);
        var endButton = (com.google.android.material.button.MaterialButton) editor.findViewById(R.id.share_picked_end);
        View duration = editor.findViewById(R.id.share_duration_inputs);
        var days = (android.widget.NumberPicker) editor.findViewById(R.id.share_duration_days);
        var hours = (android.widget.NumberPicker) editor.findViewById(R.id.share_duration_hours);
        var minutes = (android.widget.NumberPicker) editor.findViewById(R.id.share_duration_minutes);
        long[] selectedEnd = {initialEnd};
        hours.setMaxValue(23);
        minutes.setMaxValue(59);
        days.setWrapSelectorWheel(false);
        hours.setWrapSelectorWheel(false);
        Runnable syncDuration = () -> {
            long baseline = startsAt == null ? System.currentTimeMillis() : startsAt;
            int total = (int) Math.max(startsAt == null ? 1 : 0,
                    (selectedEnd[0] - baseline + 59_999L) / 60_000L);
            days.setMaxValue(Math.max(30, total / 1440));
            days.setValue(total / 1440);
            hours.setValue((total / 60) % 24);
            minutes.setValue(total % 60);
        };
        java.util.function.LongSupplier durationMillis =
                () -> (days.getValue() * 1440L + hours.getValue() * 60L + minutes.getValue()) * 60_000L;
        syncDuration.run();
        Runnable labelEnd = () -> endButton.setText(DisplayDate.format(context, selectedEnd[0]));
        labelEnd.run();
        endButton.setOnClickListener(view -> pickEndTime(context, selectedEnd[0], startsAt, end -> {
            selectedEnd[0] = end;
            labelEnd.run();
        }));
        modes.check(startsInDurationMode ? R.id.share_mode_duration : R.id.share_mode_end);
        duration.setVisibility(startsInDurationMode ? View.VISIBLE : View.GONE);
        endButton.setVisibility(startsInDurationMode ? View.GONE : View.VISIBLE);
        modes.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            boolean byDuration = id == R.id.share_mode_duration;
            duration.setVisibility(byDuration ? View.VISIBLE : View.GONE);
            endButton.setVisibility(byDuration ? View.GONE : View.VISIBLE);
            long baseline = startsAt == null ? System.currentTimeMillis() : startsAt;
            if (byDuration) {
                syncDuration.run();
            } else {
                selectedEnd[0] = baseline + durationMillis.getAsLong();
                labelEnd.run();
            }
        });

        var dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                .setTitle(startsAt == null ? R.string.edit_share_end_time : R.string.temporary_share_retention_end)
                .setView(editor)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.share_time_save, null)
                .show();
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)
                .setTextColor(context.getColor(R.color.action_blue));
        var save = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        save.setTextColor(context.getColor(R.color.action_positive));
        save.setOnClickListener(view -> {
            boolean byDuration = modes.getCheckedButtonId() == R.id.share_mode_duration;
            long now = System.currentTimeMillis();
            long selectedDuration = byDuration ? durationMillis.getAsLong() : 0;
            long end = byDuration ? (startsAt == null ? now : startsAt) + selectedDuration : selectedEnd[0];
            if (startsAt == null ? end <= now : end < startsAt) {
                Toast.makeText(context, startsAt == null ? R.string.share_end_must_be_future
                        : R.string.temporary_share_retention_invalid, Toast.LENGTH_SHORT).show();
                return;
            }
            onSave.save(end, selectedDuration);
            dialog.dismiss();
        });
    }

    interface ShareTimeAction { void save(long end, long duration); }

    private static void pickEndTime(Context context, long currentEnd, Long startsAt, java.util.function.LongConsumer onSelected) {
        Calendar end = Calendar.getInstance();
        end.setTimeInMillis(currentEnd);
        DatePickerDialog datePicker = new DatePickerDialog(context, (view, year, month, day) -> {
            end.set(year, month, day);
            new TimePickerDialog(context, (clock, hour, minute) -> {
                end.set(Calendar.HOUR_OF_DAY, hour);
                end.set(Calendar.MINUTE, minute);
                end.set(Calendar.SECOND, 0);
                end.set(Calendar.MILLISECOND, 0);
                long chosen = end.getTimeInMillis();
                if (startsAt == null ? chosen <= System.currentTimeMillis() : chosen < startsAt) {
                    Toast.makeText(context, startsAt == null ? R.string.share_end_must_be_future
                            : R.string.temporary_share_retention_invalid, Toast.LENGTH_SHORT).show();
                    return;
                }
                onSelected.accept(end.getTimeInMillis());
            }, end.get(Calendar.HOUR_OF_DAY), end.get(Calendar.MINUTE), DateFormat.is24HourFormat(context)).show();
        }, end.get(Calendar.YEAR), end.get(Calendar.MONTH), end.get(Calendar.DAY_OF_MONTH));
        datePicker.getDatePicker().setMinDate(startsAt == null ? System.currentTimeMillis() : startsAt);
        datePicker.show();
    }

    private void restoreRunningToggle() {
        if (!binding.toggle.isChecked()) {
            ignoreNextToggle = true;
            binding.toggle.setChecked(true);
        }
    }

    private void confirmStopTimedShare() {
        Context context = requireContext();
        var dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                .setTitle(R.string.confirm_stop_timed_sharing)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.stop_timed_sharing,
                        (confirmation, which) -> context.stopService(new Intent(context, TimedShareService.class)))
                .show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setTextColor(context.getColor(R.color.action_destructive));
    }
    private boolean isDown = false;
    private boolean isRunning = false;
    private float totalOffset = 0;
    private boolean skipSettle = false;
    private MainViewModel viewModel;
    private float peekHeight;

    @UiThread
    private void close() {
        if (isRunning) {
            setPosition(Position.Peeking);
        } else {
            setPosition(Position.Hidden);
        }
    }

    private boolean isSheetHidden() {
        if (binding == null) {
            return true;
        }
        return binding.sheet.getTranslationY() == 0;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        peekHeight = -getResources().getDimensionPixelSize(R.dimen.timed_share_sheet_peek_height);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DataBindingUtil.inflate(inflater, R.layout.fragment_timed_share, container, false);

        // The sheet gets taller when a long share widens the ring (fitCircleToTime). While it's fully open, keep it
        // fully open instead of leaving the new height hanging below the screen edge.
        binding.sheet.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int height = b - t, oldHeight = ob - ot;
            if (height != oldHeight && oldHeight > 0 && totalOffset == -oldHeight) {
                totalOffset = -height;
                v.setTranslationY(totalOffset);
            }
        });

        // Add rounded corners to the top of the sheet
        binding.sheet.setClipToOutline(true);
        int eightDp = getResources().getDimensionPixelSize(R.dimen.eight);
        binding.sheet.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight()+eightDp, eightDp);
            }
        });
        // Add rounded corners on the thumb decoration
        binding.thumb.setClipToOutline(true);
        int twoDp = getResources().getDimensionPixelSize(R.dimen.two);
        binding.thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), twoDp);
            }
        });

        // Set up the gesture detector to handle moving the sheet up and down
        GestureDetectorCompat detector = new GestureDetectorCompat(requireContext(), gestureListener);
        detector.setIsLongpressEnabled(false);
        binding.sheet.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isDown && event.getAction() == MotionEvent.ACTION_UP) {
                    isDown = false;
                    settle();
                }

                return detector.onTouchEvent(event);
            }
        });

        // hook up the buttons
        binding.close.setOnClickListener(v -> close());
        binding.toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (ignoreNextToggle) {
                    ignoreNextToggle = false;
                    return;
                }

                if (isChecked) {
                    startTimedShare();
                } else {
                    restoreRunningToggle();
                    confirmStopTimedShare();
                }
            }
        });
        binding.copyLink.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = viewModel.getTimedShareUrl().getValue();
                ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    ClipData clipData = ClipData.newRawUri("Amidst link", Uri.parse(url));
                    cm.setPrimaryClip(clipData);
                    // create a toast to let the user know it's done
                    Toast.makeText(requireContext(), "Link copied to clipboard", Toast.LENGTH_SHORT).show();
                }
            }
        });
        binding.shareLink.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = viewModel.getTimedShareUrl().getValue();
                Intent sendIntent = new Intent();
                sendIntent.setAction(Intent.ACTION_SEND);
                sendIntent.putExtra(Intent.EXTRA_TEXT, url);
                sendIntent.setType("text/plain");
                startActivity(Intent.createChooser(sendIntent, requireContext().getString(R.string.send_to)));
            }
        });
        binding.editShareTime.setOnClickListener(v -> editEndTime());
        binding.editShareTime.setTooltipText(getString(R.string.edit_share_end_time));
        binding.addTime.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TimedShareService svc = TimedShareService.get();
                if (svc == null) {
                    return;
                }
                Long remainingMs = viewModel.getTimedShareTimeRemaining().getValue();
                if (remainingMs == null) {
                    return;
                }
                long remainingMins = remainingMs / DateUtils.MINUTE_IN_MILLIS;
                long newDuration = remainingMs;
                if (remainingMins < 20) {
                    newDuration += 5 * DateUtils.MINUTE_IN_MILLIS;
                } else if (remainingMins < 60) {
                    newDuration += 10 * DateUtils.MINUTE_IN_MILLIS;
                } else {
                    newDuration += DateUtils.HOUR_IN_MILLIS;
                }
                svc.updateDuration(newDuration);
            }
        });
        binding.subtractTime.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TimedShareService svc = TimedShareService.get();
                if (svc == null) {
                    return;
                }
                Long remainingMs = viewModel.getTimedShareTimeRemaining().getValue();
                if (remainingMs == null) {
                    return;
                }
                long remainingMins = remainingMs / DateUtils.MINUTE_IN_MILLIS;
                if (remainingMins <= 1) {
                    restoreRunningToggle();
                    confirmStopTimedShare();
                    return;
                }
                long newDuration = remainingMs;
                if (remainingMins > 120) {
                    newDuration -= DateUtils.HOUR_IN_MILLIS;
                } else if (remainingMins > 60) {
                    newDuration -= 30 * DateUtils.MINUTE_IN_MILLIS;
                } else if (remainingMins > 20) {
                    newDuration -= 10 * DateUtils.MINUTE_IN_MILLIS;
                } else if (remainingMins > 10) {
                    newDuration -= 5 * DateUtils.MINUTE_IN_MILLIS;
                } else {
                    newDuration -= DateUtils.MINUTE_IN_MILLIS;
                }
                svc.updateDuration(newDuration);
            }
        });

        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        viewModel.getTimedShareIsRunning().observe(getViewLifecycleOwner(), this::setTimedShareRunning);
        viewModel.getOnTimedShareClicked().observe(getViewLifecycleOwner(), clickEvent -> {
            Boolean didClick = clickEvent.getEventIfNotHandled();
            if (didClick == null) {
                return;
            }
            L.i("onTimeShareClicked: " + didClick.toString());
            onTimedShareFabClicked();
        });
        viewModel.getTimedShareTimeRemaining().observe(getViewLifecycleOwner(), this::setTimeRemaining);
        viewModel.getOnCloseTimedSheet().observe(getViewLifecycleOwner(), new Observer<>() {
            @Override
            public void onChanged(Event<Boolean> booleanEvent) {
                close();
            }
        });

        return binding.sheet;
    }

    @Override
    public void onDestroyView() {
        binding = null;

        super.onDestroyView();
    }

    @UiThread
    private void onTimedShareFabClicked() {
        setPosition(Position.Expanded);
    }

    @UiThread
    private void setPosition(@NonNull Position position) {
        switch (position) {
            case Expanded:
                L.i("TimedShareFragment.setPosition");
                totalOffset = -binding.sheet.getHeight();
                viewModel.setTimedShareSheetDismissable(true);
                break;
            case Hidden:
                totalOffset = 0;
                viewModel.setTimedShareSheetDismissable(false);
                break;
            case Peeking:
                totalOffset = -getResources().getDimensionPixelSize(R.dimen.timed_share_sheet_peek_height);
                viewModel.setTimedShareSheetDismissable(false);
                break;
        }

        updateBannerViews(totalOffset, true);
        binding.sheet.animate().translationY(totalOffset);
    }

    @UiThread
    private void setTimeRemaining(long seconds) {
        if (seconds < 1) {
            binding.timeRemaining.setText(R.string.off);
            binding.burnDown.setTimeRemaining(0);
        } else {
            HoursMinutesSeconds hm = new HoursMinutesSeconds(seconds);
            if (hm.hours > 0) {
                binding.timeRemaining.setText(getString(R.string.hours_abbreviated_msg, hm.hours));
            } else if (hm.minutes > 0) {
                binding.timeRemaining.setText(getString(R.string.minutes_abbreviated_msg, hm.minutes));
            } else {
                binding.timeRemaining.setText(getString(R.string.seconds_abbreviated_msg, hm.seconds));
            }

            float remaining = (float)seconds / (float)viewModel.getTimedShareDuration();
            binding.burnDown.setTimeRemaining(remaining);
        }
        fitCircleToTime();
    }

    /** The time's own text size, before fitCircleToTime ever shrinks it. */
    private float defaultTimeTextPx;

    /**
     * Keeps the time (and the edit chevron beside it) inside the burn-down ring. Shares can run for days ("168h" or
     * more), so the ring grows from its usual 80dp to fit the text with a margin, and the blue strip grows with it to
     * keep clear space under the drag handle. The ring is sized for the widest text with the same number of digits,
     * so it only changes size when the digit count does, not every minute. Past a 200dp ring the text shrinks instead.
     */
    @UiThread
    private void fitCircleToTime() {
        if (binding == null) return;
        float dp = getResources().getDisplayMetrics().density;
        android.widget.TextView time = binding.timeRemaining;
        if (defaultTimeTextPx == 0) defaultTimeTextPx = time.getTextSize();
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, defaultTimeTextPx);

        float ring = 10 * dp;            // CircularProgressView's stroke
        float margin = 10 * dp;          // clear space between the text and the inside of the ring
        float chevron = binding.editShareTime.getVisibility() == View.VISIBLE ? 18 * dp : 0;
        String widest = time.getText().toString().replaceAll("[0-9]", "8");
        float textWidth = time.getPaint().measureText(widest);
        float textHeight = time.getLineHeight();
        // The text is a box centred in the circle, so the circle must reach its corners.
        float needed = (float) Math.hypot(textWidth + chevron + 2 * margin, textHeight) + 2 * ring;

        float min = 80 * dp;
        float max = 200 * dp;
        if (needed > max) {
            float scale = (max - 2 * ring) / (needed - 2 * ring);
            time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, defaultTimeTextPx * scale);
            needed = max;
        }
        int size = Math.round(Math.max(min, needed));
        ViewGroup.LayoutParams lp = binding.burnDown.getLayoutParams();
        if (lp.width != size || lp.height != size) {
            lp.width = size;
            lp.height = size;
            binding.burnDown.setLayoutParams(lp);
        }
        // The ring is centred in the strip: keep 30dp above it (under the 16dp-deep drag handle) and below it.
        int strip = Math.max(Math.round(132 * dp), size + Math.round(60 * dp));
        ViewGroup.LayoutParams sp = binding.mapTexture.getLayoutParams();
        if (sp.height != strip) {
            sp.height = strip;
            binding.mapTexture.setLayoutParams(sp);
        }
    }

    @UiThread
    private void setTimedShareRunning(boolean isRunning) {
        this.isRunning = isRunning;

        // Check if our updating of the toggle will change anything. If so,
        // tell the onCheck listener to ignore it.
        if (binding.toggle.isChecked() != this.isRunning) {
            ignoreNextToggle = true;
            binding.toggle.setChecked(this.isRunning);
        }
        binding.copyLink.setEnabled(this.isRunning);
        binding.shareLink.setEnabled(this.isRunning);
        binding.subtractTime.setEnabled(this.isRunning);
        binding.addTime.setEnabled(this.isRunning);
        binding.timeRemaining.setEnabled(this.isRunning);
        binding.timeRemaining.setTranslationX(this.isRunning ? -8 * getResources().getDisplayMetrics().density : 0);
        binding.editShareTime.setVisibility(this.isRunning ? View.VISIBLE : View.GONE);
        fitCircleToTime(); // the chevron takes room inside the ring
        binding.burnDown.setEnabled(this.isRunning);
        binding.thumb.setEnabled(this.isRunning);

        if (this.isRunning) {
            binding.mapTexture.setImageResource(R.drawable.ic_timed_share_map_texture_on);
            // If the sheet is not in view, have it peek out
            if (isSheetHidden()) {
                setPosition(Position.Peeking);
            }
        } else {
            binding.mapTexture.setImageResource(R.drawable.ic_timed_share_map_texture_off);
            setPosition(Position.Hidden);
        }
        updateBannerViews(binding.sheet.getTranslationY(), false);
    }

    @UiThread
    private void settle() {
        if (skipSettle) {
            skipSettle = false;
            return;
        }
        float offset = binding.sheet.getTranslationY();
        float midOffset = -binding.sheet.getHeight() / 2.0f;
        if (offset < midOffset) {
            setPosition(Position.Expanded);
        } else {
            if (isRunning) {
                setPosition(Position.Peeking);
            } else {
                setPosition(Position.Hidden);
            }
        }
    }

    @UiThread
    private void startTimedShare() {
        Context ctx = requireContext();
        if (!Permissions.checkForegroundLocationPermission(ctx)) {
            Toast.makeText(ctx, R.string.location_permission_needed, Toast.LENGTH_LONG).show();
            ignoreNextToggle = true;
            binding.toggle.setChecked(false);
            return;
        }
        Intent i = TimedShareService.newIntent(ctx, TimedShareService.ACTION_START);
        ContextCompat.startForegroundService(ctx, i);
    }

    @UiThread
    private void updateBannerViews(float translationY, boolean animate) {
        if (!isRunning) {
            if (animate) {
                binding.burnDown.animate().alpha(1.0f);
                binding.timeRemaining.animate().translationY(0);
                binding.editShareTime.animate().translationY(0);
                binding.subtractTime.animate().translationY(0).translationX(0);
                binding.addTime.animate().translationY(0).translationX(0);
            } else {
                binding.burnDown.setAlpha(1.0f);
                binding.timeRemaining.setTranslationY(0);
                binding.editShareTime.setTranslationY(0);
                binding.subtractTime.setTranslationY(0);
                binding.subtractTime.setTranslationX(0);
                binding.addTime.setTranslationY(0);
                binding.addTime.setTranslationX(0);
            }
            return;
        }

        float minY = -binding.sheet.getHeight();
        float range = Math.abs(minY) - Math.abs(peekHeight);
        float progress = 1.0f - (peekHeight - translationY)/range;
        progress = Math.min(progress, 1.0f);
        float verticalShift = -getResources().getDimensionPixelSize(R.dimen.twentyFour);
        verticalShift *= progress;
        float horizontalShift = getResources().getDimensionPixelSize(R.dimen.eight);
        horizontalShift *= progress;

        if (animate) {
            binding.burnDown.animate().alpha(1.0f - progress);
            binding.timeRemaining.animate().translationY(verticalShift);
            binding.editShareTime.animate().translationY(verticalShift);
            binding.subtractTime.animate().translationY(verticalShift).translationX(horizontalShift);
            binding.addTime.animate().translationY(verticalShift).translationX(-horizontalShift);
        } else {
            binding.burnDown.setAlpha(1.0f - progress);
            binding.timeRemaining.setTranslationY(verticalShift);
            binding.editShareTime.setTranslationY(verticalShift);
            binding.subtractTime.setTranslationY(verticalShift);
            binding.subtractTime.setTranslationX(horizontalShift);
            binding.addTime.setTranslationY(verticalShift);
            binding.addTime.setTranslationX(-horizontalShift);
        }
    }

    private final GestureDetector.SimpleOnGestureListener gestureListener = new GestureDetector.SimpleOnGestureListener() {

        /*
        The accumulator exists because when we move the sheet, future events from the gesture
        detector include the amount that we moved the sheet. For example, without the accumulator:
        1) We get an onScroll with a distanceY of -50, so we translate the sheet by 50.
        2) On the next move event, the gesture detector looks at the position of the gesture
        relative to the view's NEW position, so if the user finger moved an extra -10, the gesture
        event would report a change of 40, because (-10 + 50).

        The accumulator just remembers what the previous distanceY was and removes that amount
        from future gesture events, so we don't get a sheet that's always bouncing back and forth.
        */
        float accumulator;

        @Override
        public boolean onDown(MotionEvent e) {
            // We have to intercept this in order for the detector to continue trying to detect
            // a scroll or a fling
            isDown = true;
            accumulator = 0;
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
//            L.i("onFling - velY: " + velocityY);
//            isDown = false;
//            skipSettle = true;
//            if (velocityY < 0) {
//                close();
//            } else {
//                setPosition(Position.Expanded);
//            }
//            return true;
            return false;
        }

        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
            distanceY += accumulator;
            accumulator = distanceY;
            totalOffset -= distanceY;

            // we don't want to go beyond the 'expanded' position, so we use Math.max
            float transY = Math.max(totalOffset, -binding.sheet.getHeight());
            updateBannerViews(transY, false);
            binding.sheet.setTranslationY(transY);
            viewModel.setTimedShareSheetDismissable(false);

            return true;
        }

        @Override
        public boolean onSingleTapUp(MotionEvent e) {
            L.i("single tap up");
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            L.i("single tap confirmed");
            return true;
        }
    };
}
