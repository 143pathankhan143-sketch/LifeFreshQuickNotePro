# User Preferences

- Always communicate with the user in Hinglish (conversational Hindi written in Latin script / English mix), regardless of whether the user writes in English, Hindi, or Hinglish.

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
