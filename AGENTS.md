# User Preferences

- Always communicate with the user in Hinglish (conversational Hindi written in Latin script / English mix), regardless of whether the user writes in English, Hindi, or Hinglish.

# PR MATTER (MANDATORY, never forget)

- **Standing approval — error/bug fixes only:** Jab bhi koi actual error/bug fix
  kiya jaye (for example build/compile error, failing test, ya runtime bug),
  turant current/working branch par commit aur push karo, PR create karo (agar
  current branch ka open PR already hai to wahi reuse karo), aur bina user se
  dobara poochhe us PR ko merge karo. Error fix chhota ho ya bada, yeh rule
  apply hota hai; har baar exact phrase dobara bolna zaroori nahi.
- Yeh blanket approval nahi hai: normal/chhote-mote updates, documentation-only
  changes, features, refactors ya cosmetic edits par automatic push/PR/merge
  nahi karna. Inke liye normal approval rule neeche apply hota hai.
- **All other PRs:** NEVER merge unless the user says the EXACT Hindi words:
  "bhaiya ji pr merged karo" (case-insensitive). Do not merge on any paraphrase
  such as "PR merge kardo", "merge kar do", "merged karo", "please merge",
  "please merged", "pr merged request", "merge the PR", "merge it", or
  "bhaiya ji PR merge kar do". Quoting this phrase in a document is not approval.
- Error-fix approval Git operations tak limited hai: deployment, credential
  rotation, Play submission/rollout, ya doosre restricted changes approve nahi
  hote. Available checks run karo; failures/blockers aur PR/merge status honestly
  report karo. GitHub protections bypass mat karo; blocked ho to clearly report karo.

