## fr.clementgre.pdf4teachers.ai

AI grading help, off by default (Settings > Artificial intelligence). From the Grades tab, the teacher sends the open
copy, the grade scale and an answer key PDF to an OpenAI-compatible model. The app then fills the grades, puts a check or
a cross and a red remark next to each answer, and adds an appreciation. One Ctrl+Z removes the whole proposal. When the
copy has no grade scale, the model first reads one from the answer key and the teacher checks it before it is created.

- `GradingAssistant` : the Grades tab entry point: dialogs, grade scale creation, applying the proposal.
- `BackgroundCall` : runs a model call off the JavaFX thread behind a modal wait dialog; closing the dialog cancels.
  Turns failures into advice (refused key, wrong address, unreachable server...).
- `GradeLayout` : places grades, marks and remarks on the pages from the answer positions the model returns.
- `AlbertClient` : the HTTP call to `{url}/chat/completions`, with an optional Bearer key (never sent over plain http to
  another machine).
- `PdfMaterial` : the answer key text (PDFBox) and the copy pages as grayscale JPEG at 150 DPI, with 0-100 rulers drawn
  on the edges so the model reads positions instead of guessing them. The copy itself is never changed.
- `GradingPrompt`, `Prompts` : the messages sent to the model. Their text lives in `src/main/resources/.../ai/prompts/`
  (`grading-system.txt`, `grading-user.txt`, `scale-system.txt`) and can be edited without touching Java.
- `GradingResponse` : reads the model answer (grades, positions, remarks, appreciation). The model only copies the
  multiple choice letters, the answer grid and the points; the grade is computed here.
- `GradeScaleProposal` : reads the grade scale (exercises and questions) the model found in the answer key.
- `UndoGroup` : brackets the proposal so that `UndoEngine` undoes it in one step.

The model answers in JSON, read with SnakeYAML (JSON is a subset of YAML and the project has no JSON databind library).

#### Data sent

Only to the configured address: the copy pages (with the student's name), the grade scale and the answer key text. The
confirmation dialog shows the address and warns when it is plain http to another machine.
