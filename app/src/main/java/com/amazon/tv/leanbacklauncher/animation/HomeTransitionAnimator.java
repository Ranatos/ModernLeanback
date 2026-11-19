package com.amazon.tv.leanbacklauncher.animation;

import android.animation.ObjectAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

/** One transform for the entire scene, including row labels, tabs and the apps page. */
public final class HomeTransitionAnimator extends ForwardingAnimatorSet {
    private final View scene;
    private final boolean entering;

    public HomeTransitionAnimator(View scene, boolean entering) {
        this.scene = scene;
        this.entering = entering;
        float fromScale = entering ? 0.985f : 1f;
        float toScale = entering ? 1f : 0.985f;
        mDelegate.playTogether(
                ObjectAnimator.ofFloat(scene, View.ALPHA, entering ? 0f : 1f, entering ? 1f : 0f),
                ObjectAnimator.ofFloat(scene, View.SCALE_X, fromScale, toScale),
                ObjectAnimator.ofFloat(scene, View.SCALE_Y, fromScale, toScale));
        mDelegate.setDuration(entering ? 180 : 140);
        mDelegate.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
    }

    @Override public void setupStartValues() {
        scene.setPivotX(scene.getWidth() / 2f);
        scene.setPivotY(scene.getHeight() / 2f);
        scene.setAlpha(entering ? 0f : 1f);
        scene.setScaleX(entering ? 0.985f : 1f);
        scene.setScaleY(entering ? 0.985f : 1f);
    }

    @Override public void start() {
        setupStartValues();
        super.start();
    }

    @Override public void reset() {
        scene.setAlpha(1f);
        scene.setScaleX(1f);
        scene.setScaleY(1f);
    }
}
