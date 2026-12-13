## fr.clementgre.pdf4teachers.ai

AI grading help, off by default. It sends the open copy, the grade scale and an answer key to an OpenAI-compatible
model, then puts grades, remarks and an appreciation on the copy. One Ctrl+Z undoes it.

- `GradingAssistant` : Grades tab button, dialogs, applies the result.
- `BatchGrading` : second button; the open copy, checked by the teacher, is the reference to grade the copies without grades, one after the other.
- `ReferenceCopy` : the reference copy as text for the prompt (grades and remarks, no image).
- `BackgroundCall` : runs the call in a thread behind a wait dialog.
- `GradeLayout` : places grades and remarks on the pages, beside the answers even in columns (`FreeSpace`).
- `AlbertClient` : HTTP call to `{url}/chat/completions`; on HTTP 429, waits (Retry-After, else 60 s) and retries up to 3 times.
- `PdfMaterial` : answer key text, copy pages as JPEG with rulers, a band of a page for `QuestionView`.
- `Prompts`, `GradingPrompt` : the prompts, in `src/main/resources/.../ai/prompts/*.txt`.
- `CopyReading` : first call of the read-then-grade mode; a vision model transcribes the handwriting and gives the answer positions. It runs when the setting "Modèle de lecture" is filled; the second call, to the grading model, then sends the text only, no image.
- `CopyReadings` : saves what was read on each copy (text and position by scale line path) next to its edit file, as `.lecture` (moved, copied and deleted with it); the single call mode saves the positions only. Read by `QuestionView`.
- `QuestionView` : the "Par question" tab; one scale line from copy to copy with the scan crop, what was read and the grade, graded with the keyboard (arrows, `0`, `T`, `+`, `-`).
- `GradingResponse` : reads the model answer and computes the multiple choice grade.
- `GradeScaleProposal` : reads the grade scale from the answer key.
- `UndoGroup` : makes the proposal one undo step.
