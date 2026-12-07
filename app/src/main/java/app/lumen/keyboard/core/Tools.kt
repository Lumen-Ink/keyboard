package app.lumen.keyboard.core

/* Werkzeugleiste: was es gibt. Die Wirkung steht im KeyboardController, die Darstellung in ui/. */

/** Reihenfolge wie in der Leiste. Übersetzen gibt es bewusst nicht (kein Internet). */
enum class ToolAction { MENU, CLIPBOARD, EMOJI, CURSOR, ONE_HANDED, INCOGNITO, SETTINGS, VOICE }

enum class Panel { NONE, MENU, CLIPBOARD, EDIT }

enum class OneHanded { OFF, RIGHT, LEFT }

enum class EditAction { LEFT, RIGHT, UP, DOWN, WORD_LEFT, WORD_RIGHT, START, END, SELECT, SELECT_ALL, COPY, CUT, PASTE }

/** Befehle, die das Textfeld selbst ausführt. */
enum class FieldCommand { SELECT_ALL, COPY, CUT, PASTE }
