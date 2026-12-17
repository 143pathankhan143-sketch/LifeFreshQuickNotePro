# User Preferences

- Always communicate with the user in Hinglish (conversational Hindi written in Latin script / English mix), regardless of whether the user writes in English, Hindi, or Hinglish.

# Agent command restriction (mandatory)

- AI agent neeche diye gaye commands kabhi execute nahi karega, chahe task ya
  verification ke liye kaha gaya ho. Inhe user apne local Android/Gradle
  environment mein khud chalayega:
  - `gradle :app:assembleDebug`
  - `gradle :app:testDebugUnitTest`
  - `gradle :app:lintDebug`

# Verification scope (mandatory)

- Sirf badli hui files aur unse seedha judi files check karo, taaki changes se
  naya error na aaye. Poore project ki checking default mein mat karo.
- Agar user koi error bheje, tab us error se judi files/flow check karo; zaroorat
  ho to usse seedha judi aur files bhi check kar sakte ho.

# PR workflow (mandatory)

- **Standing approval — error/bug fixes only:** Jab bhi koi actual error/bug fix
  kiya jaye (for example build/compile error, failing test, ya runtime bug),
  turant current/working branch par commit aur push karo, PR create karo (agar
  current branch ka open PR already hai to wahi reuse karo), aur bina user se
  dobara poochhe us PR ko merge karo. Error fix chhota ho ya bada, yeh rule
  apply hota hai; har baar nayi approval maangna zaroori nahi.
- Yeh blanket approval nahi hai: normal/chhote-mote updates, documentation-only
  changes, features, refactors ya cosmetic edits par automatic push/PR/merge
  nahi karna. Inke liye user ki explicit approval chahiye.
- Error-fix approval Git operations tak limited hai: deployment, credential
  rotation, Play submission/rollout, ya doosre restricted changes approve nahi
  hote. Available checks run karo; failures/blockers aur PR/merge status honestly
  report karo. GitHub protections bypass mat karo; blocked ho to clearly report karo.
