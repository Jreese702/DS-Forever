# FigureRules (Kotlin) -> libfigure (C++): one description, one set of blobs

`FigureNative.draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray?` (premultiplied ARGB, w*h; null = cannot be drawn, and why in `lastError()`).
`desc` is plain ASCII lines, fields split by one space; `#n` = index into blobs. Unknown line kinds are an error (null), never ignored.

    figure 1                                      first line, the format's version
    body #m2 #skin [#bone]                        the body: .m2, its .skin, the face shape's .bone
    second #m2 #skin g1,g2,...                    a second model on the body's bones (by bone name checksum), its shown geosets
    geosets 0,401,501,...                         the body's shown geosets (mesh part ids)
    canvas W H                                    the body texture sheet
    layer #tex x y w h blend                      painted in order; blend = 0 opaque, 1 alpha, 4 multiply, 6 overlay, 7 screen (the data's own numbers; its 1 = plain copy is sent as 0, its 9 and 15 = by the picture's alpha as 1)
    tex TYPE #tex                                 a texture of the body by the model's texture type (hair, cape, eyes...); TYPE 1 = the canvas
    part #m2 #skin ATTACH scale [mirror]          a gear model at the body's attachment point ATTACH
    ptex TYPE #tex                                a texture of the part named last
    pgeo g1,g2,...                                the part's shown geosets, when not all
    turn DEG                                      the figure's turn

Texture blobs are decoded: `RGBA` + u32le width + u32le height + width*height*4 bytes. All other blobs are the game's raw files.
A line kind the trial needs and this list lacks: add it HERE first, with one line, and say so in the report.

Added by the drawing library (step 2):

    margin PERCENT                                clear space on every side, whole or decimal percent; 5 when not given (the trial's sheet used 9)
    head ROOM                                     only the head (the body's geoset group 32), the picture ROOM faces high; no shadow
    file FID #n                                   a file one of the models names itself: raw .skel / .anim, or a decoded texture. Ask `needs()` which

- `layer` blend, more numbers: 7 screen, 9 and 15 alpha. **In the data 1 means a plain copy, not alpha: write the data's 1 as 0, and gear as 1.**
  (Checked in ChrModelTextureLayer: the base skin has 1, everything the 20 figures paint over it has 15.) x y w h must lie inside the canvas.
- `FigureNative.skinOf(m2): Int` = file id of the model's .skin (0 = none). `FigureNative.slim(m2): ByteArray?` = the 28 MB body cut to about 3 MB,
  usable everywhere in place of the .m2; null = keep the whole file. `FigureNative.needs(desc, blobs): IntArray?` = ids to add as `file` lines:
  plus = raw file, minus = texture to decode. Call it again after adding a raw one. A texture you cannot get may be left out (see next line).
- After a drawn picture `lastError()` is "" or notes, one per line: `skipped ...` = a piece is NOT in the picture (show the emblem),
  `plain ...` = a piece is there without its second (shine) texture, as in the trial. No note for what nobody could see (no opacity, or a lone marker
  triangle inside the body: the Skyborne's, when the feather colour chosen is "none"). `lastError()` belongs to the calling thread.
- `drawUntil(desc, blobs, w, h, stop: BooleanArray?)`: the same, given up soon after stop[0] becomes true (null, "stopped").
- Every part draws before every `second`, whatever the order of the lines.
- Premultiplied ints go into a Bitmap with copyPixelsFromBuffer (R,G,B,A bytes); Bitmap.setPixels / createBitmap(int[]) want them NOT premultiplied.

From FigureRules (step 1): the textures a model names itself (type 0) are written by FigureRules as `file` lines already, so `needs()` names only those that are not on this device (`Figure.plain`; the notes then say `plain ...`, the picture is fine); a texture type with no `tex` / `ptex` / `file` line = that batch is skipped, not an error. No model met needs .skel or .anim: the 10 bodies keep Stand and the closed hand inside the .m2.
"hand closed" is not sent: a `part` at ATTACH 1 / 2 closes the right / left hand (trial rule). A `second` model takes its textures from the body's canvas and `tex` lines.
Not on the device: `FigureRules.dress(look, tables, has)` leaves out a missing `.bone` (12 faces' shapes are in no build: all undead men, two night elf women) and missing own textures, and lists them in `Figure.plain`. Every file in `Figure.files` is needed: never send an empty blob in its place (the library refuses it).

The drawing as a program, for pictures made while the game runs (`libfiguredraw.so slim|needs|draw <in> <out>`, FigureHelper.kt; draw/job.h):

- in: `FGJ1`, int32 w, h, int32 descLen, desc, int32 n, n x (int32 len, bytes). slim: n = 1, no desc; w and h count for draw only. Nothing may follow.
- out: `FGO1`, int32 kind, int32 len (bytes), payload, int32 noteLen, notes. kind 1 = slim's bytes, 2 = needs' int32s, 3 = the picture, 0 = refused, the notes say why.
  Written to `<out>.part`, then renamed.
- exit: 0 = there is an answer (a refusal too), 3 = out of memory, 4 = bad input, 5 = the answer could not be written; a signal = a crash.
- `needs` never looks into unpacked textures: their first 12 bytes will do.
- `FigureNative.start` / `ended` start it with posix_spawn and vfork. Java's ProcessBuilder may fork, which copies the page tables of the launcher.
