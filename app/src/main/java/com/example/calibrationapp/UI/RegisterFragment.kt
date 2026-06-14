package com.example.calibrationapp.UI

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.calibrationapp.R
import com.example.calibrationapp.databinding.FragmentRegisterBinding
import com.example.calibrationapp.utils.UserPreferences

class RegisterFragment : Fragment() {

    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRegisterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnRegister.setOnClickListener {
            val name     = binding.etName.text.toString().trim()
            val email    = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()

            // Validation
            if (name.isEmpty()) {
                binding.etName.error = "Name required"
                return@setOnClickListener
            }
            if (email.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                binding.etEmail.error = "Valid email required"
                return@setOnClickListener
            }
            if (password.length < 6) {
                binding.etPassword.error = "Min 6 characters"
                return@setOnClickListener
            }

            // Save locally
            UserPreferences.register(requireContext(), name, email, password)

            Toast.makeText(requireContext(), "Account created! Please login.", Toast.LENGTH_SHORT).show()

            // Login screen pe bhejo
            findNavController().navigate(R.id.action_register_to_login)
        }

        // Login pe jaao
        binding.tvLogin.setOnClickListener {
            findNavController().navigate(R.id.action_register_to_login)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}