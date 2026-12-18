package com.example.arambh.ui.splash

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.arambh.MainActivity
import com.example.arambh.databinding.ActivitySplashBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private var logoAnimatorSet: AnimatorSet? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.splashRoot) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        playOpenLogoAnimation()

        lifecycleScope.launch {
            delay(SPLASH_DELAY_MS)
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(
                    OVERRIDE_TRANSITION_OPEN,
                    android.R.anim.fade_in,
                    android.R.anim.fade_out
                )
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
            finish()
        }
    }

    private fun playOpenLogoAnimation() {
        val density = resources.displayMetrics.density
        val slideOffset = 18f * density

        binding.cardSplashLogo.scaleX = 0.55f
        binding.cardSplashLogo.scaleY = 0.55f
        binding.cardSplashLogo.translationY = slideOffset
        binding.ivSplashFlame.scaleX = 0.72f
        binding.ivSplashFlame.scaleY = 0.72f
        binding.tvSplashTitle.translationY = 14f * density
        binding.tvSplashTagline.translationY = 12f * density

        val badgePop = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.cardSplashLogo, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(binding.cardSplashLogo, "scaleX", 0.55f, 1f),
                ObjectAnimator.ofFloat(binding.cardSplashLogo, "scaleY", 0.55f, 1f),
                ObjectAnimator.ofFloat(binding.cardSplashLogo, "translationY", slideOffset, 0f)
            )
            duration = 520L
            interpolator = OvershootInterpolator(1.25f)
        }

        val glowPulse = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.viewSplashGlow, "alpha", 0f, 0.9f, 0.55f),
                ObjectAnimator.ofFloat(binding.viewSplashGlow, "scaleX", 0.65f, 1.16f, 1.0f),
                ObjectAnimator.ofFloat(binding.viewSplashGlow, "scaleY", 0.65f, 1.16f, 1.0f)
            )
            startDelay = 120L
            duration = 820L
            interpolator = DecelerateInterpolator()
        }

        val flamePulse = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.ivSplashFlame, "scaleX", 0.72f, 1.12f, 1.0f),
                ObjectAnimator.ofFloat(binding.ivSplashFlame, "scaleY", 0.72f, 1.12f, 1.0f)
            )
            startDelay = 180L
            duration = 720L
            interpolator = DecelerateInterpolator()
        }

        val titleReveal = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.tvSplashTitle, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(binding.tvSplashTitle, "translationY", 14f * density, 0f)
            )
            startDelay = 260L
            duration = 420L
            interpolator = DecelerateInterpolator()
        }

        val taglineReveal = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.tvSplashTagline, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(binding.tvSplashTagline, "translationY", 12f * density, 0f)
            )
            startDelay = 390L
            duration = 420L
            interpolator = DecelerateInterpolator()
        }

        logoAnimatorSet = AnimatorSet().apply {
            playTogether(badgePop, glowPulse, flamePulse, titleReveal, taglineReveal)
            start()
        }
    }

    override fun onDestroy() {
        logoAnimatorSet?.cancel()
        logoAnimatorSet = null
        super.onDestroy()
    }

    private companion object {
        const val SPLASH_DELAY_MS = 1450L
    }
}
