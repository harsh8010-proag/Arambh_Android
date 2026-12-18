package com.example.arambh.ui.schedule

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.lifecycle.lifecycleScope
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.entity.StudySession
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.databinding.DialogSessionEditorBinding
import com.example.arambh.util.DateTimeUtils
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SessionEditorBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogSessionEditorBinding? = null
    private val binding get() = _binding!!

    private var subjects: List<Subject> = emptyList()
    private var selectedSubjectIndex: Int = 0
    private var selectedDayOfWeek: Int = 1 // 1 = Monday .. 7 = Sunday
    private var editingSession: StudySession? = null

    private var startHour = 18
    private var startMinute = 0
    private var endHour = 19
    private var endMinute = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogSessionEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        selectedDayOfWeek = arguments?.getInt(ARG_DEFAULT_DAY, DateTimeUtils.currentDayOfWeekOneToSeven())
            ?: DateTimeUtils.currentDayOfWeekOneToSeven()

        arguments?.getString(ARG_DEFAULT_START)?.let { startStr ->
            parseTime(startStr)?.let { (h, m) ->
                startHour = h
                startMinute = m
            }
        }
        arguments?.getString(ARG_DEFAULT_END)?.let { endStr ->
            parseTime(endStr)?.let { (h, m) ->
                endHour = h
                endMinute = m
            }
        }

        setupDayDropdown()
        updateTimeButtons()
        setupListeners()
        loadInitialData()
    }

    private fun setupDayDropdown() {
        val dayLabels = listOf(
            "Monday",
            "Tuesday",
            "Wednesday",
            "Thursday",
            "Friday",
            "Saturday",
            "Sunday"
        )
        val dayAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            dayLabels
        )
        binding.actvDayOfWeek.setAdapter(dayAdapter)
        binding.actvDayOfWeek.setText(dayLabels[(selectedDayOfWeek - 1).coerceIn(0, 6)], false)
        binding.actvDayOfWeek.setOnItemClickListener { _, _, position, _ ->
            selectedDayOfWeek = position + 1
        }
    }

    private fun setupListeners() {
        binding.btnStartTime.setOnClickListener {
            TimePickerDialog(
                requireContext(),
                { _, hourOfDay, minute ->
                    startHour = hourOfDay
                    startMinute = minute
                    binding.tvTimeError.visibility = View.GONE
                    updateTimeButtons()
                },
                startHour,
                startMinute,
                false
            ).show()
        }

        binding.btnEndTime.setOnClickListener {
            TimePickerDialog(
                requireContext(),
                { _, hourOfDay, minute ->
                    endHour = hourOfDay
                    endMinute = minute
                    binding.tvTimeError.visibility = View.GONE
                    updateTimeButtons()
                },
                endHour,
                endMinute,
                false
            ).show()
        }

        binding.btnCancelSlot.setOnClickListener { dismiss() }
        binding.btnSaveSlot.setOnClickListener { saveSession() }
    }

    private fun loadInitialData() {
        val sessionId = arguments?.getLong(ARG_SESSION_ID, -1L)?.takeIf { it > 0L }
        val db = AppDatabase.getInstance(requireContext())

        viewLifecycleOwner.lifecycleScope.launch {
            val loadedSubjects = withContext(Dispatchers.IO) {
                db.subjectDao().getAll()
            }
            val loadedSession = if (sessionId != null) {
                withContext(Dispatchers.IO) { db.studySessionDao().getById(sessionId) }
            } else {
                null
            }

            if (_binding == null) return@launch

            subjects = loadedSubjects
            editingSession = loadedSession

            val subjectNames = subjects.map { it.name }
            val subjectAdapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                subjectNames
            )
            binding.actvSessionSubject.setAdapter(subjectAdapter)
            binding.actvSessionSubject.setOnItemClickListener { _, _, position, _ ->
                selectedSubjectIndex = position
            }

            if (loadedSession != null) {
                binding.tvSessionEditorTitle.setText(R.string.edit_study_slot)
                binding.btnSaveSlot.setText(R.string.btn_update_slot)

                selectedDayOfWeek = loadedSession.dayOfWeek
                val dayNames = listOf(
                    "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
                )
                binding.actvDayOfWeek.setText(dayNames[(selectedDayOfWeek - 1).coerceIn(0, 6)], false)

                parseTime(loadedSession.startTime)?.let { (h, m) ->
                    startHour = h
                    startMinute = m
                }
                parseTime(loadedSession.endTime)?.let { (h, m) ->
                    endHour = h
                    endMinute = m
                }
                updateTimeButtons()

                val matchedIndex = subjects.indexOfFirst { it.id == loadedSession.subjectId }
                selectedSubjectIndex = if (matchedIndex >= 0) matchedIndex else 0
            } else {
                selectedSubjectIndex = 0
            }

            if (subjects.isNotEmpty()) {
                binding.actvSessionSubject.setText(subjects[selectedSubjectIndex].name, false)
            }
        }
    }

    private fun parseTime(hhmm: String): Pair<Int, Int>? {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return h to m
    }

    private fun updateTimeButtons() {
        val start24 = DateTimeUtils.formatTime24h(startHour, startMinute)
        val end24 = DateTimeUtils.formatTime24h(endHour, endMinute)
        binding.btnStartTime.text = DateTimeUtils.format24hToDisplay(start24)
        binding.btnEndTime.text = DateTimeUtils.format24hToDisplay(end24)
    }

    private fun saveSession() {
        val startTotalMins = startHour * 60 + startMinute
        val endTotalMins = endHour * 60 + endMinute
        if (endTotalMins <= startTotalMins) {
            binding.tvTimeError.visibility = View.VISIBLE
            return
        }
        binding.tvTimeError.visibility = View.GONE

        val selectedSubject = subjects.getOrNull(selectedSubjectIndex) ?: return
        val start24 = DateTimeUtils.formatTime24h(startHour, startMinute)
        val end24 = DateTimeUtils.formatTime24h(endHour, endMinute)
        val existing = editingSession
        val db = AppDatabase.getInstance(requireContext().applicationContext)

        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                if (existing == null) {
                    db.studySessionDao().insert(
                        StudySession(
                            dayOfWeek = selectedDayOfWeek,
                            startTime = start24,
                            endTime = end24,
                            subjectId = selectedSubject.id
                        )
                    )
                } else {
                    db.studySessionDao().update(
                        existing.copy(
                            dayOfWeek = selectedDayOfWeek,
                            startTime = start24,
                            endTime = end24,
                            subjectId = selectedSubject.id
                        )
                    )
                }
            }
            if (isAdded) dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "SessionEditorBottomSheet"
        private const val ARG_SESSION_ID = "arg_session_id"
        private const val ARG_DEFAULT_DAY = "arg_default_day"
        private const val ARG_DEFAULT_START = "arg_default_start"
        private const val ARG_DEFAULT_END = "arg_default_end"

        fun newInstance(
            sessionId: Long? = null,
            defaultDayOfWeek: Int = DateTimeUtils.currentDayOfWeekOneToSeven(),
            defaultStartTime: String? = null,
            defaultEndTime: String? = null
        ): SessionEditorBottomSheet {
            return SessionEditorBottomSheet().apply {
                arguments = Bundle().apply {
                    if (sessionId != null) putLong(ARG_SESSION_ID, sessionId)
                    putInt(ARG_DEFAULT_DAY, defaultDayOfWeek)
                    if (!defaultStartTime.isNullOrBlank()) putString(ARG_DEFAULT_START, defaultStartTime)
                    if (!defaultEndTime.isNullOrBlank()) putString(ARG_DEFAULT_END, defaultEndTime)
                }
            }
        }
    }
}
