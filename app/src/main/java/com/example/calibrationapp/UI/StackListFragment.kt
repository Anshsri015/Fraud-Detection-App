package com.example.calibrationapp.UI

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.calibrationapp.R
import com.example.calibrationapp.databinding.FragmentStackListBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class StackListFragment : Fragment() {

    private var _binding: FragmentStackListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStackListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val docsDir = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOCUMENTS
        )

        val stacks = docsDir.listFiles { f ->
            f.isDirectory && File(f, "length").exists()
        }?.sortedByDescending { it.lastModified() } ?: emptyList()

        if (stacks.isEmpty()) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.rvStacks.visibility = View.GONE
        } else {
            binding.tvEmpty.visibility = View.GONE
            binding.rvStacks.visibility = View.VISIBLE
            binding.rvStacks.layoutManager = LinearLayoutManager(requireContext())
            binding.rvStacks.adapter = StackAdapter(stacks) { stackName ->
                val bundle = Bundle().apply { putString("stackName", stackName) }
                findNavController().navigate(R.id.action_stackList_to_capture, bundle)
            }
        }

        binding.btnNewStack.setOnClickListener {
            val prefs = requireContext().getSharedPreferences("calibration", android.content.Context.MODE_PRIVATE)
            val calibPath = prefs.getString("calib_path", null)

            if (calibPath != null && java.io.File(calibPath).exists()) {
                findNavController().navigate(R.id.action_stackList_to_measurement)
            } else {
                android.app.AlertDialog.Builder(requireContext())
                    .setTitle("Calibration Required")
                    .setMessage("first calibrate camera , then you can make stack.")
                    .setPositiveButton("Calibrate Now") { d, _ ->
                        d.dismiss()
                        findNavController().navigate(R.id.action_stackList_to_instruction)
                    }
                    .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
                    .show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class StackAdapter(
    private val stacks: List<File>,
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<StackAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvStackItemName)
        val tvMeta: TextView = view.findViewById(R.id.tvStackItemMeta)
        val tvDate: TextView = view.findViewById(R.id.tvStackItemDate)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_stack, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val stack = stacks[position]
        holder.tvName.text = stack.name

        val lengthCount = File(stack, "length").listFiles { f -> f.extension == "jpg" }?.size ?: 0
        val heightCount = File(stack, "height").listFiles { f -> f.extension == "jpg" }?.size ?: 0
        val depthCount  = File(stack, "depth").listFiles  { f -> f.extension == "jpg" }?.size ?: 0
        holder.tvMeta.text = "L:$lengthCount  H:$heightCount  D:$depthCount photos"

        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        holder.tvDate.text = sdf.format(Date(stack.lastModified()))

        holder.itemView.setOnClickListener { onClick(stack.name) }
    }

    override fun getItemCount() = stacks.size
}