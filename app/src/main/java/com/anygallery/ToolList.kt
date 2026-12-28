package com.anygallery

import android.graphics.Bitmap
import android.widget.LinearLayout
import android.widget.ScrollView
import android.view.View

/**
 * The editor's tool list, in the order shown in the tool strip.
 * To add a tool: write a Tool (or a SimpleTool like below) and add it to all().
 * Slider order inside each SimpleTool must match the v(i) indexes used in Fx.kt.
 */
object Tools {

    private fun s(label: String, min: Int, max: Int, def: Int) = Slider(label, min, max, def)

    /** A section of the tool strip: a name and the tools inside it (owner request: group the blunt tool list). */
    class ToolGroup(val name: String, val tools: List<Tool>)

    /**
     * The editor's sections, in the order shown. Each tool instance exists once, here.
     * To add a tool: put it into the section where it belongs (or make a new ToolGroup).
     */
    fun groups(): List<ToolGroup> = listOf(
        ToolGroup("Adjust", listOf(auto(), tune(), details(), CurvesTool(), whiteBalance(), SelectiveTool())),
        ToolGroup("Crop", listOf(CropTool(), RotateTool(), perspective(), expand())),
        ToolGroup("Filters", listOf(looks(), vintage(), retrolux(), noir(), bw(), grain(), grunge(), drama(), hdr(), tonal())),
        ToolGroup("Doodle", listOf(DoodleTool(), TextTool(), BrushTool(false), BrushTool(true))),
        ToolGroup("Effects", listOf(vignette(), lensBlur(), glow(), frames(), face(), doubleExposure()))
    )

    /** Flat list of every tool (kept for code that does not care about sections). */
    fun all(): List<Tool> = groups().flatMap { it.tools }

    private fun looks() = SimpleTool("Looks", listOf(s("Intensity", 0, 100, 100)),
        listOf(Group("Look", Fx.lookNames)), fx = Fx::looks)

    /** One-tap auto enhance (tones + a little colour). */
    private fun auto() = SimpleTool("Auto", listOf(s("Strength", 0, 100, 70), s("Colour boost", 0, 100, 30)), fx = Fx::auto)

    private fun tune() = SimpleTool(
        "Tune",
        listOf(s("Brightness", -100, 100, 0), s("Contrast", -100, 100, 0), s("Saturation", -100, 100, 0),
            s("Ambiance", -100, 100, 0), s("Highlights", -100, 100, 0), s("Shadows", -100, 100, 0), s("Warmth", -100, 100, 0)),
        fx = Fx::tune
    )

    private fun details() = SimpleTool("Details", listOf(s("Structure", -100, 100, 0), s("Sharpening", 0, 100, 0)), fx = Fx::details)

    private fun whiteBalance() = SimpleTool("White balance", listOf(s("Temperature", -100, 100, 0), s("Tint", -100, 100, 0)),
        listOf(Group("Mode", listOf("Manual", "Auto"))), fx = Fx::whiteBalance)

    private fun perspective() = SimpleTool(
        "Perspective",
        listOf(s("Tilt vertical", -100, 100, 0), s("Tilt horizontal", -100, 100, 0), s("Rotate", -45, 45, 0), s("Scale %", 50, 150, 100)),
        listOf(Group("Fill", listOf("Smart", "Black", "White"))), fx = Fx::perspective
    )

    private fun expand() = SimpleTool(
        "Expand",
        listOf(s("Top %", 0, 50, 0), s("Bottom %", 0, 50, 0), s("Left %", 0, 50, 0), s("Right %", 0, 50, 0)),
        listOf(Group("Fill", listOf("Smart", "Black", "White", "Mirror"))), fx = Fx::expand
    )

    private fun vignette() = SimpleTool(
        "Vignette", listOf(s("Outer brightness", -100, 100, -50), s("Inner brightness", -100, 100, 0), s("Size", 0, 100, 50)),
        usesPoint = true, fx = Fx::vignette
    )

    private fun frames() = SimpleTool(
        "Frames", listOf(s("Width", 0, 30, 5)),
        listOf(Group("Style", listOf("Simple", "Polaroid", "Rounded", "Double line")), Group("Colour", listOf("White", "Black", "Cream", "Gray"))),
        fx = Fx::frames
    )

    private fun lensBlur() = SimpleTool(
        "Lens blur", listOf(s("Blur", 0, 100, 40), s("Transition", 0, 100, 40), s("Size", 0, 100, 40)),
        listOf(Group("Shape", listOf("Radial", "Linear"))), usesPoint = true, fx = Fx::lensBlur
    )

    private fun glow() = SimpleTool("Glamour glow", listOf(s("Glow", 0, 100, 40), s("Saturation", -100, 100, 0), s("Warmth", -100, 100, 0)), fx = Fx::glow)

    private fun tonal() = SimpleTool("Tonal contrast", listOf(s("High tones", -100, 100, 0), s("Mid tones", -100, 100, 30), s("Low tones", -100, 100, 0)),
        intensity = true, fx = Fx::tonalContrast)

    private fun hdr() = SimpleTool("HDR scape", listOf(s("Strength", 0, 100, 50), s("Brightness", -100, 100, 0), s("Saturation", -100, 100, 0)),
        listOf(Group("Style", listOf("Nature", "People", "Fine", "Strong"))), intensity = true, fx = Fx::hdr)

    private fun drama() = SimpleTool("Drama", listOf(s("Strength", 0, 100, 50), s("Saturation", -100, 100, -20)),
        listOf(Group("Style", listOf("Drama 1", "Drama 2", "Bright 1", "Bright 2", "Dark 1", "Dark 2"))), intensity = true, fx = Fx::drama)

    private fun grunge() = SimpleTool("Grunge", listOf(s("Brightness", -100, 100, 0), s("Contrast", -100, 100, 10), s("Texture", 0, 100, 50), s("Saturation", -100, 100, 0)),
        listOf(Group("Style", listOf("Style 1", "Style 2", "Style 3", "Style 4"))), intensity = true, fx = Fx::grunge)

    private fun grain() = SimpleTool("Grainy film", listOf(s("Grain", 0, 100, 40), s("Size", 0, 100, 30)),
        listOf(Group("Style", listOf("Soft", "Medium", "Strong"), 1)), fx = Fx::grain)

    private fun vintage() = SimpleTool("Vintage",
        listOf(s("Brightness", -100, 100, 0), s("Saturation", -100, 100, 0), s("Style strength", 0, 100, 80), s("Blur", 0, 100, 0), s("Vignette", 0, 100, 40)),
        listOf(Group("Style", Fx.tintNames)), fx = Fx::vintage)

    private fun retrolux() = SimpleTool("Retrolux",
        listOf(s("Brightness", -100, 100, 0), s("Saturation", -100, 100, 0), s("Scratches", 0, 100, 30), s("Light leaks", 0, 100, 40), s("Seed", 0, 30, 3)),
        listOf(Group("Style", listOf("Sepia", "Faded", "Cross", "Gold"))), intensity = true, fx = Fx::retrolux)

    private fun noir() = SimpleTool("Noir", listOf(s("Strength", 0, 100, 100), s("Brightness", -100, 100, 0), s("Fade", 0, 100, 0), s("Grain", 0, 100, 20)),
        listOf(Group("Style", listOf("Classic", "Wash", "Dark", "Light"))), fx = Fx::noir)

    private fun bw() = SimpleTool("Black & white", listOf(s("Brightness", -100, 100, 0), s("Contrast", -100, 100, 0), s("Grain", 0, 100, 0)),
        listOf(Group("Style", listOf("Neutral", "Contrast", "Bright", "Dark", "Red filter", "Green filter", "Blue filter"))), intensity = true, fx = Fx::blackWhite)

    private fun face() = SimpleTool("Face", listOf(s("Skin smoothing", 0, 100, 50), s("Eye clarity", 0, 100, 40), s("Face spotlight", 0, 100, 20)),
        intensity = true, fx = Fx::faceEnhance)

    private fun doubleExposure(): Tool {
        val holder = arrayOfNulls<Bitmap>(1)       // the second photo
        return object : SimpleTool(
            "Double exposure",
            listOf(s("Opacity", 0, 100, 50), s("Scale %", 50, 200, 100), s("Move X", -100, 100, 0), s("Move Y", -100, 100, 0)),
            listOf(Group("Blend", listOf("Normal", "Lighten", "Darken", "Multiply", "Screen", "Overlay", "Add"))),
            fx = { src, t -> Fx.doubleExposure(src, t, holder[0]) }
        ) {
            override fun panel(host: EditorHost): View {
                val scroll = super.panel(host) as ScrollView
                val col = scroll.getChildAt(0) as LinearLayout
                col.addView(host.activity.chip(if (holder[0] == null) "Choose second photo" else "Change second photo", true) {
                    host.pickImage { b -> if (b != null) { holder[0] = b; host.rebuildPanel(); host.requestPreview() } }
                }, 0)
                return scroll
            }
            override fun reset() { super.reset(); holder[0] = null }
        }
    }
}
