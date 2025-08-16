package com.example.storytime

import android.app.Dialog
import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import com.example.storytime.databinding.FragmentDataLimitBinding
import java.util.concurrent.TimeUnit

class DataLimitDialogFragment : DialogFragment() {

    private var _binding: FragmentDataLimitBinding? = null
    private val binding get() = _binding!!
    private var timer: CountDownTimer? = null
    var onRequestProListener: (() -> Unit)? = null

    companion object {
        private const val ARG_COOLDOWN_SECONDS = "cooldown_seconds"
        fun newInstance(cooldownSeconds: Long): DataLimitDialogFragment {
            val args = Bundle()
            args.putLong(ARG_COOLDOWN_SECONDS, cooldownSeconds)
            val fragment = DataLimitDialogFragment()
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = FragmentDataLimitBinding.inflate(LayoutInflater.from(context))
        isCancelable = false

        binding.requestProBtn.setOnClickListener {
            onRequestProListener?.invoke()
            binding.requestProBtn.isEnabled = false
            binding.requestProBtn.text = "Request Sent"
        }

        val cooldown = arguments?.getLong(ARG_COOLDOWN_SECONDS) ?: 180L
        startCountdown(cooldown)

        return AlertDialog.Builder(requireActivity())
            .setView(binding.root)
            .create()
    }

    private fun startCountdown(seconds: Long) {
        timer?.cancel()
        timer = object : CountDownTimer(seconds * 1000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                // Null check to prevent crash if dialog is dismissed while timer is running
                if (_binding != null) {
                    val minutes = TimeUnit.MILLISECONDS.toMinutes(millisUntilFinished)
                    val secondsPart = TimeUnit.MILLISECONDS.toSeconds(millisUntilFinished) - TimeUnit.MINUTES.toSeconds(minutes)
                    binding.countdownText.text = String.format("%02d:%02d", minutes, secondsPart)
                }
            }

            override fun onFinish() {
                // Null check to prevent crash
                if (_binding != null) {
                    binding.countdownText.text = "00:00"
                }
                // Dismiss only if the fragment is still attached to an activity
                if (isAdded) {
                    dismiss()
                }
            }
        }.start()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        timer?.cancel()
        _binding = null
    }
}