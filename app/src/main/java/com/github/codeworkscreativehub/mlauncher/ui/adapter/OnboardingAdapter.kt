package com.github.codeworkscreativehub.mlauncher.ui.adapter

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.github.codeworkscreativehub.mlauncher.BuildConfig
import com.github.codeworkscreativehub.mlauncher.R
import com.github.codeworkscreativehub.mlauncher.ui.onboarding.OnboardingPageFragment

class OnboardingAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {

    // Return the number of pages
    // The lite version has no accessibility service, so it skips the last page
    override fun getItemCount(): Int = if (BuildConfig.LITE) 3 else 4

    // Return the corresponding fragment for each page
    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> OnboardingPageFragment.Companion.newInstance(R.layout.fragment_onboarding_page_one)
            1 -> OnboardingPageFragment.Companion.newInstance(R.layout.fragment_onboarding_page_two)
            2 -> OnboardingPageFragment.Companion.newInstance(R.layout.fragment_onboarding_page_three)
            3 -> OnboardingPageFragment.Companion.newInstance(R.layout.fragment_onboarding_page_four)
            else -> throw IllegalArgumentException("Invalid page position: $position")
        }
    }
}