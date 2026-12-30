package com.gomoku;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Animatable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

/** A single interruptible transition. The board never waits on model loading or an animation. */
final class LaunchMotion implements ViewTreeObserver.OnPreDrawListener {
    private final ViewGroup root;
    private ImageView art;
    private boolean closed;

    private LaunchMotion(ViewGroup view) { root=view; }

    static LaunchMotion install(Activity activity,Bundle state) {
        if (state!=null || !Intent.ACTION_MAIN.equals(activity.getIntent().getAction())) return null;
        if (Build.VERSION.SDK_INT>=26 && !android.animation.ValueAnimator.areAnimatorsEnabled()) return null;
        // Some launchers omit the system splash icon, especially on secondary displays.
        // Hand off its static starting pose to the first composited application frame.
        if (Build.VERSION.SDK_INT>=31) Platform.attach(activity);
        LaunchMotion motion=new LaunchMotion(activity.findViewById(android.R.id.content));
        motion.root.getViewTreeObserver().addOnPreDrawListener(motion);
        return motion;
    }

    @android.annotation.TargetApi(31)
    private static final class Platform {
        static void attach(Activity activity) {
            activity.getSplashScreen().setOnExitAnimationListener(view -> view.remove());
        }
    }

    @Override public boolean onPreDraw() {
        root.getViewTreeObserver().removeOnPreDrawListener(this);
        if (closed || !UiTheme.motion(root)) return true;
        art=new ImageView(root.getContext());
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        art.setBackgroundColor(root.getResources().getColor(R.color.canvas));
        art.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        art.setImageResource(R.drawable.launch_pair);
        art.layout(0,0,root.getWidth(),root.getHeight());
        root.getOverlay().add(art);
        if (art.getDrawable() instanceof Animatable) ((Animatable)art.getDrawable()).start();
        art.animate().alpha(0f).setDuration(540)
                .setInterpolator(t -> {
                    float fade=Math.max(0f,(t-.38f)/.62f);
                    return fade*fade*(3f-2f*fade);
                })
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) { finish(); }
                }).start();
        return true;
    }

    void finish() {
        if (closed) return;
        closed=true;
        if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(this);
        if (art==null) return;
        art.animate().setListener(null).cancel();
        if (art.getDrawable() instanceof Animatable) ((Animatable)art.getDrawable()).stop();
        root.getOverlay().remove(art);
        art=null;
    }
}
