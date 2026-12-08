package com.echotype.app

import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.echotype.app.srt.Cue
import com.echotype.app.srt.Srt

class WordAdapter(private val cues: MutableList<Cue>) : RecyclerView.Adapter<WordAdapter.VH>() {

    var selected: Int = -1
    private var focusedEdit: EditText? = null

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val idx: TextView = v.findViewById(R.id.wIdx)
        val time: TextView = v.findViewById(R.id.wTime)
        val edit: EditText = v.findViewById(R.id.wText)
        var watcher: TextWatcher? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_word, parent, false))

    override fun getItemCount(): Int = cues.size

    override fun onBindViewHolder(h: VH, position: Int) {
        if (position !in cues.indices) return
        val cue = cues[position]
        h.idx.text = (position + 1).toString()
        h.time.text = Srt.formatTime(cue.startMs)

        h.watcher?.let { h.edit.removeTextChangedListener(it) }
        h.edit.setText(cue.text)
        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun afterTextChanged(s: Editable?) {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION && p in cues.indices) {
                    cues[p].text = s?.toString() ?: ""
                }
            }
        }
        h.edit.addTextChangedListener(w)
        h.watcher = w

        h.itemView.setBackgroundColor(if (position == selected) 0x2AA22BFF else 0x00000000)
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) {
                selected = p
                notifyDataSetChanged()
            }
        }
        h.edit.setOnFocusChangeListener { v, has -> if (has) focusedEdit = v as EditText }
        h.edit.setOnClickListener { focusedEdit = h.edit }
    }

    fun cursorInSelectedText(): Int = focusedEdit?.selectionStart ?: 0
}
