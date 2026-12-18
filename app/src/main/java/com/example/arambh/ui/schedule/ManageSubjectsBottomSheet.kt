package com.example.arambh.ui.schedule

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.databinding.DialogManageSubjectsBinding
import com.example.arambh.databinding.DialogSubjectEditorBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ManageSubjectsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogManageSubjectsBinding? = null
    private val binding get() = _binding!!

    private lateinit var subjectAdapter: SubjectAdapter
    private var currentSubjectCount: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogManageSubjectsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        subjectAdapter = SubjectAdapter(
            onEditClick = { subject -> showSubjectEditorDialog(subject) },
            onDeleteClick = { subject -> confirmDeleteSubject(subject) }
        )
        binding.rvManageSubjects.layoutManager = LinearLayoutManager(requireContext())
        binding.rvManageSubjects.adapter = subjectAdapter

        binding.btnAddNewSubject.setOnClickListener {
            showSubjectEditorDialog(null)
        }

        val subjectDao = AppDatabase.getInstance(requireContext()).subjectDao()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                subjectDao.observeAll().collect { subjects ->
                    currentSubjectCount = subjects.size
                    subjectAdapter.submitList(subjects)
                }
            }
        }
    }

    private fun showSubjectEditorDialog(existing: Subject?) {
        val editorBinding = DialogSubjectEditorBinding.inflate(layoutInflater)
        var selectedColorHex = existing?.colorCode ?: SWATCH_HEX_COLORS.first()

        if (existing != null) {
            editorBinding.etSubjectName.setText(existing.name)
            editorBinding.etSubjectName.setSelection(existing.name.length)
        }

        val swatchHolders = mutableListOf<Pair<String, ImageView>>()
        val swatchSizePx = (38 * resources.displayMetrics.density).toInt()
        val swatchGapPx = (14 * resources.displayMetrics.density).toInt()
        val checkSizePx = (20 * resources.displayMetrics.density).toInt()

        fun refreshSwatchSelection() {
            swatchHolders.forEach { (hex, checkView) ->
                checkView.visibility =
                    if (hex.equals(selectedColorHex, ignoreCase = true)) View.VISIBLE else View.GONE
            }
        }

        SWATCH_HEX_COLORS.forEachIndexed { index, hex ->
            val container = FrameLayout(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(swatchSizePx, swatchSizePx).apply {
                    marginEnd = swatchGapPx
                }
                background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_tag_pill)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor(hex))
                isClickable = true
                isFocusable = true
            }

            val checkIcon = ImageView(requireContext()).apply {
                layoutParams = FrameLayout.LayoutParams(checkSizePx, checkSizePx, Gravity.CENTER)
                setImageResource(R.drawable.ic_check_small)
                visibility = View.GONE
            }
            container.addView(checkIcon)
            container.setOnClickListener {
                selectedColorHex = hex
                refreshSwatchSelection()
            }

            swatchHolders.add(hex to checkIcon)
            if (index < 4) {
                editorBinding.llSwatchRow1.addView(container)
            } else {
                editorBinding.llSwatchRow2.addView(container)
            }
        }
        refreshSwatchSelection()

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (existing == null) R.string.add_subject_title else R.string.edit_subject_title)
            .setView(editorBinding.root)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = editorBinding.etSubjectName.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    editorBinding.tilSubjectName.error =
                        getString(R.string.error_subject_name_required)
                    return@setOnClickListener
                }
                editorBinding.tilSubjectName.error = null

                val db = AppDatabase.getInstance(requireContext().applicationContext)
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        if (existing == null) {
                            db.subjectDao().insert(
                                Subject(name = name, colorCode = selectedColorHex)
                            )
                        } else {
                            db.subjectDao().update(
                                existing.copy(name = name, colorCode = selectedColorHex)
                            )
                        }
                    }
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun confirmDeleteSubject(subject: Subject) {
        if (currentSubjectCount <= 1) {
            Toast.makeText(
                requireContext(),
                R.string.cannot_delete_last_subject,
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_subject_title)
            .setMessage(getString(R.string.delete_subject_message, subject.name))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                val db = AppDatabase.getInstance(requireContext().applicationContext)
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        db.subjectDao().deleteById(subject.id)
                    }
                }
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "ManageSubjectsBottomSheet"
        private val SWATCH_HEX_COLORS = listOf(
            "#3B82F6", // Blue
            "#8B5CF6", // Purple
            "#FF6B1A", // Smart Arambh Orange
            "#10B981", // Emerald
            "#F59E0B", // Amber
            "#F43F5E", // Rose
            "#14B8A6", // Teal
            "#6366F1"  // Indigo
        )

        fun newInstance(): ManageSubjectsBottomSheet = ManageSubjectsBottomSheet()
    }
}
