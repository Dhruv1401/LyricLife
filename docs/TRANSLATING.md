# Translate the app

Each language is one plain text file in `app/src/main/assets/lang/`. Line 12 of `hi.txt` is line 12 of
`en.txt` in Hindi. That is the whole format.

**Fix a sentence:** change that line and send a pull request.

**Add a language:**

1. Copy `en.txt` to your language code, for example `it.txt`, and translate line by line.
2. Add `{"it", "Italiano"}` to `LANGUAGES` in `ui/Tr.java`, and `it` to `res/xml/locales.xml`.
3. Run `tools/test.sh`. `LangTest` tells you which line is off.

Rules that keep it working:

- Keep `%s` where a value goes, `%%` for a percent sign, and `\n` for a new line.
- An empty line shows the English text, so a half-finished file is already useful.
- Names of layouts, looks and backgrounds stay as they are: people share them by name.
- Short beats exact. A button has room for one or two words.

A new text in the code has to be added to `en.txt` and, on the same line, to every other file.
