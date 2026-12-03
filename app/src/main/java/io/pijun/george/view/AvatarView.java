package io.pijun.george.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;

import com.squareup.picasso.Picasso;
import com.squareup.picasso.Target;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import io.pijun.george.database.FriendRecord;
import xyz.zood.george.TemporaryFriendShares;

public class AvatarView extends View implements Target {

    private AvatarRenderer renderer;
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glyphPath = new Path();
    private final RectF batteryOutline = new RectF();
    private boolean locationDisabled;
    private boolean lowBattery;
    @Nullable private FriendRecord friendSharingStatus;
    private final Runnable sharingChanged = this::updateFriendSharingStatus;

    public AvatarView(Context context) {
        super(context);
        init();
    }

    public AvatarView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AvatarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    @UiThread
    private void init() {
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, getWidth(), getHeight(), getWidth()/2.0f);
            }
        });
        setClipToOutline(true);

        renderer = new AvatarRenderer(getContext(), isInEditMode());
    }

    /** Used by the friend bar and its folders. Avatars elsewhere keep their normal opacity. */
    public void setFriendSharingStatus(@NonNull FriendRecord friend) {
        friendSharingStatus = friend;
        updateFriendSharingStatus();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (friendSharingStatus != null) updateFriendSharingStatus();
    }

    @Override
    protected void onDetachedFromWindow() {
        TemporaryFriendShares.removeListener(sharingChanged);
        removeCallbacks(sharingChanged);
        super.onDetachedFromWindow();
    }

    private void updateFriendSharingStatus() {
        TemporaryFriendShares.removeListener(sharingChanged);
        removeCallbacks(sharingChanged);
        FriendRecord friend = friendSharingStatus;
        if (friend == null || friend.receivingBoxId != null) {
            setAlpha(1f);
            return;
        }
        if (isAttachedToWindow()) TemporaryFriendShares.addListener(sharingChanged);
        var share = TemporaryFriendShares.get(friend, false);
        long now = System.currentTimeMillis();
        boolean live = share != null && share.live(now);
        setAlpha(live ? 1f : .5f);
        if (live && isAttachedToWindow()) postDelayed(sharingChanged, share.end - now);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        renderer.draw(canvas);
        if (locationDisabled) drawBadge(canvas, false);
        if (lowBattery) drawBadge(canvas, true);
    }

    public void setStatusBadges(boolean locationDisabled, boolean lowBattery) {
        if (this.locationDisabled == locationDisabled && this.lowBattery == lowBattery) return;
        this.locationDisabled = locationDisabled;
        this.lowBattery = lowBattery;
        setClipToOutline(!locationDisabled && !lowBattery);
        invalidate();
        String location = locationDisabled ? getContext().getString(xyz.zood.george.R.string.location_services_off) : "";
        String battery = lowBattery ? getContext().getString(xyz.zood.george.R.string.friend_low_battery) : "";
        setContentDescription(locationDisabled && lowBattery ? location + ", " + battery : location + battery);
    }

    private void drawBadge(Canvas canvas, boolean battery) {
        float radius = getWidth() * .17f;
        float x = battery ? getWidth() - radius : radius;
        canvas.save();
        canvas.translate(x, radius);
        canvas.scale(radius, radius);
        badgePaint.setStyle(Paint.Style.FILL);
        badgePaint.setColor(Color.WHITE);
        canvas.drawCircle(0, 0, 1f, badgePaint);
        badgePaint.setColor(battery ? 0xff994514 : 0xff48576b);
        canvas.drawCircle(0, 0, .85f, badgePaint);
        badgePaint.setColor(Color.WHITE);
        badgePaint.setStyle(Paint.Style.STROKE);
        badgePaint.setStrokeWidth(.14f);
        badgePaint.setStrokeCap(Paint.Cap.ROUND);
        badgePaint.setStrokeJoin(Paint.Join.ROUND);
        if (battery) {
            batteryOutline.set(-.51f, -.29f, .39f, .29f);
            canvas.drawRoundRect(batteryOutline, .1f, .1f, badgePaint);
            canvas.drawLine(.56f, -.11f, .56f, .11f, badgePaint);
            canvas.drawLine(-.32f, -.08f, -.32f, .08f, badgePaint);
        } else {
            glyphPath.reset();
            glyphPath.moveTo(-.48f, -.04f);
            glyphPath.lineTo(.43f, -.44f);
            glyphPath.lineTo(.07f, .47f);
            glyphPath.lineTo(-.08f, .1f);
            glyphPath.close();
            canvas.drawPath(glyphPath, badgePaint);
            canvas.drawLine(-.47f, -.47f, .47f, .47f, badgePaint);
        }
        canvas.restore();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        renderer.setDiameter(w);
        invalidate();
    }

    public void setImage(@Nullable Bitmap img) {
        renderer.setImage(img);
        invalidate();
    }

    public void setUsername(@NonNull String username) {
        renderer.setUsername(username);
        invalidate();
    }

    /** Updates the fallback initial without clearing a profile photo already loaded for this tile. */
    public void setDisplayName(@NonNull String name) {
        renderer.setDisplayName(name);
        invalidate();
    }

    //region Picasso target

    @Override
    public void onBitmapFailed(Drawable errorDrawable) {
        setImage(null);
    }

    @Override
    public void onBitmapLoaded(Bitmap bitmap, Picasso.LoadedFrom from) {
        setImage(bitmap);
    }

    @Override
    public void onPrepareLoad(Drawable placeHolderDrawable) {}

    //endregion

}
