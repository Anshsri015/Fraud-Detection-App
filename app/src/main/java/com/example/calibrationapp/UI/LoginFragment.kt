package com.example.calibrationapp.UI

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.calibrationapp.R
import com.example.calibrationapp.databinding.FragmentLoginBinding
import com.example.calibrationapp.utils.UserPreferences
import java.io.File

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnLogin.setOnClickListener {
            val email    = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()

            if (email.isEmpty()) {
                binding.etEmail.error = "Email required"
                return@setOnClickListener
            }
            if (password.isEmpty()) {
                binding.etPassword.error = "Password required"
                return@setOnClickListener
            }

            val success = UserPreferences.login(requireContext(), email, password)

            if (success) {
                // Calibration check
                val prefs = requireContext().getSharedPreferences("calibration", android.content.Context.MODE_PRIVATE)
                val calibPath = prefs.getString("calib_path", null)

                if (calibPath != null && File(calibPath).exists()) {
                    // Calibration hai — measurement pe jao
                    findNavController().navigate(R.id.action_login_to_measurement)
                } else {
                    // Calibration nahi hai — instruction pe jao
                    findNavController().navigate(R.id.action_login_to_instruction)
                }
            } else {
                Toast.makeText(requireContext(), "Invalid email or password", Toast.LENGTH_SHORT).show()
            }
        }

        // Register pe jao
        binding.tvRegister.setOnClickListener {
            findNavController().navigate(R.id.action_login_to_register)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}