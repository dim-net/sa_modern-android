package com.samodern.android

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class VpadEditorActivity : AppCompatActivity() {
    private lateinit var vpadOverlay: VirtualPadOverlay
    private lateinit var sizeSeek: SeekBar
    private lateinit var alphaSeek: SeekBar
    private lateinit var infoLabel: TextView
    private lateinit var dbgButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#1B1E24"))
        }

        vpadOverlay = VirtualPadOverlay(this, editorMode = true)
        root.addView(
            vpadOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(210, 16, 18, 22))
            setPadding(20, 12, 20, 12)
        }

        infoLabel = TextView(this).apply {
            text = "Mode editor: semua slot tampil — ketuk & geser untuk mengatur"
            setTextColor(Color.WHITE)
            textSize = 12f
        }
        panel.addView(infoLabel)

        val sliders = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sliders.addView(TextView(this).apply { text = "Ukuran "; setTextColor(Color.LTGRAY); textSize = 11f })
        sizeSeek = SeekBar(this).apply {
            max = 150 // 0.5 .. 2.0
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    vpadOverlay.selectedSlot?.let {
                        it.scale = 0.5f + p / 100f
                        vpadOverlay.invalidate()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliders.addView(sizeSeek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        sliders.addView(TextView(this).apply { text = "  Opasitas "; setTextColor(Color.LTGRAY); textSize = 11f })
        alphaSeek = SeekBar(this).apply {
            max = 80 // 0.2 .. 1.0
            progress = ((vpadOverlay.layoutCfg.alpha - 0.2f) * 100f).toInt().coerceIn(0, 80)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    vpadOverlay.layoutCfg.alpha = 0.2f + p / 100f
                    vpadOverlay.invalidate()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliders.addView(alphaSeek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(sliders)

        // Baris pratinjau per situasi + semua slot
        val previewScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val previewRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        previewRow.addView(Button(this).apply {
            text = "SEMUA"
            textSize = 10f
            setOnClickListener {
                vpadOverlay.editorShowAll = true
                infoLabel.text = "Pratinjau: SEMUA SLOT"
            }
        })
        for (ctx in VpadContext.values()) {
            previewRow.addView(Button(this).apply {
                text = ctx.label
                textSize = 10f
                setOnClickListener {
                    vpadOverlay.editorShowAll = false
                    vpadOverlay.editorPreviewContext = ctx
                    infoLabel.text = "Pratinjau: ${ctx.label}"
                }
            })
        }
        previewScroll.addView(previewRow)
        panel.addView(previewScroll)

        // Baris aksi editor
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        dbgButton = Button(this).apply {
            text = if (vpadOverlay.layoutCfg.debugOverlay) "Debug: ON" else "Debug: OFF"
            textSize = 11f
            setOnClickListener {
                vpadOverlay.layoutCfg.debugOverlay = !vpadOverlay.layoutCfg.debugOverlay
                text = if (vpadOverlay.layoutCfg.debugOverlay) "Debug: ON" else "Debug: OFF"
            }
        }
        btnRow.addView(dbgButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(Button(this).apply {
            text = "Reset"
            textSize = 11f
            setOnClickListener {
                vpadOverlay.layoutCfg = VpadLayoutStore.reset(this@VpadEditorActivity)
                alphaSeek.progress = ((vpadOverlay.layoutCfg.alpha - 0.2f) * 100f).toInt().coerceIn(0, 80)
                dbgButton.text = if (vpadOverlay.layoutCfg.debugOverlay) "Debug: ON" else "Debug: OFF"
                vpadOverlay.invalidate()
                Toast.makeText(this@VpadEditorActivity, "Tata letak direset", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(Button(this).apply {
            text = "Simpan"
            textSize = 11f
            setOnClickListener {
                VpadLayoutStore.save(this@VpadEditorActivity, vpadOverlay.layoutCfg)
                Toast.makeText(this@VpadEditorActivity, "Tata letak disimpan", Toast.LENGTH_SHORT).show()
                finish()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(btnRow)

        vpadOverlay.onSelectionChanged = { slot ->
            if (slot != null) {
                infoLabel.text = "Slot terpilih: ${slot.label} (${slot.id})"
                sizeSeek.progress = ((slot.scale - 0.5f) * 100f).toInt().coerceIn(0, 150)
            } else {
                infoLabel.text = "Ketuk & geser slot untuk memindah posisi"
            }
        }

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        root.addView(panel, params)
        setContentView(root)
    }
}
