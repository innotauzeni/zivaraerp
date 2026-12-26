# Testing LTI 1.3, xAPI and cmi5

How to check, step by step, that Zivara works with Moodle and other LMSs, with outside LTI tools, and with xAPI / cmi5 content. Start with section 1, which needs nothing outside your computer.

| What you're testing | Needs a public https address? | Section |
|---|---|---|
| xAPI and cmi5 packages play and complete lessons | No | [1](#1-xapi-and-cmi5-on-your-own-computer) |
| Activities exported from Zivara run in another LMS | No (upload a file) | [2](#2-check-exported-scorm-in-a-real-lms-player) |
| Sending learning records to an outside LRS | No (Zivara calls out) | [3](#3-forward-learning-records-to-an-outside-lrs) |
| Moodle (or Canvas…) opening Zivara courses, grades going back | **Yes** | [4](#4-give-zivara-a-temporary-public-address) and [5](#5-moodle-opens-zivara-courses-lti-13) |
| Zivara lessons opening an outside LTI tool | **Yes** | [6](#6-zivara-opens-an-outside-lti-tool) |

---

## 1. xAPI and cmi5 on your own computer

This repository includes two tiny test packages:

- [`samples/xapi-sample.zip`](samples/xapi-sample.zip): an xAPI (Tin Can) lesson about the water cycle
- [`samples/cmi5-sample.zip`](samples/cmi5-sample.zip): a cmi5 assignable unit about photosynthesis

Each page shows the learner's name, sends statements to Zivara's built-in learning record store, and has a **"send completed"** button.

1. Sign in as a teacher, open a course → **Curriculum** → **Add lesson** → **SCORM / xAPI package**, drop `xapi-sample.zip`, **Save**. You should see "xAPI (Tin Can) package ready". Repeat with `cmi5-sample.zip` ("cmi5 package ready").
2. Sign in as a learner enrolled in that course and open the lesson. The log should show `experienced → HTTP 200` (xAPI), or `fetch → got the auth token`, `LMS.LaunchData → launchMode Normal` and `initialized → HTTP 200` (cmi5).
3. Click **send "completed"**. Within about 15 seconds the lesson is ticked in the course contents.
4. As an administrator, open **Integrations → LMS, LTI & xAPI → Learning records (xAPI)** and you'll see the statements.
5. As the teacher, click **Results** on the lesson to see the learner as completed.

To rebuild the samples: `node scripts/samples/build-xapi-samples.mjs`.

Real-world packages to try next: in **Articulate Storyline or Rise**, publish for LMS and choose *xAPI (Tin Can API)* or *cmi5*; in **iSpring Suite**, choose *xAPI*. Rustici's free "Golf examples" packages (SCORM 1.2, SCORM 2004, xAPI and cmi5) are at <https://scorm.com/scorm-explained/technical-scorm/golf-examples/>. That page didn't respond while this guide was being written, so if it's down, use the samples above.

## 2. Check exported SCORM in a real LMS player

1. Open an interactive activity in the builder and click **SCORM** to download it.
2. Upload the .zip to **SCORM Cloud** (Rustici's free trial, <https://cloud.scorm.com/>) or to any Moodle course (*Add an activity → SCORM package*).
3. Play it, finish it, and check the LMS records the score and *passed* / *failed*.

You can also upload the same .zip back into Zivara as a **SCORM / xAPI package** lesson; that round trip is covered by the automated tests.

## 3. Forward learning records to an outside LRS

1. Create a free LRS. Options include **Veracity Learning LRS** (<https://lrs.io/>), SCORM Cloud (it has an LRS under *LRS*), Learning Locker or Watershed. Copy its **xAPI endpoint**, **key** and **secret**.
2. In Zivara: **Integrations → LMS, LTI & xAPI → Learning records (xAPI)** → *Also send records to another LRS*. Paste them, tick **Forward statements**, **Save**.
3. Complete a lesson or an interactive activity as a learner. The statement appears in the outside LRS within seconds, and the "sent so far" counter goes up. If something is wrong, "Last error" explains it.

## 4. Give Zivara a temporary public address

Moodle and outside tools call Zivara from the internet, so `localhost` won't work. For testing, use a free **Cloudflare Quick Tunnel**; no Cloudflare account is needed ([Cloudflare's guide](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/)).

1. Install it once, in PowerShell:
   ```powershell
   winget install --id Cloudflare.cloudflared
   ```
2. With Zivara running on IIS (port 8095), start the tunnel:
   ```powershell
   cloudflared tunnel --url http://localhost:8095 --http-host-header localhost:8095
   ```
   It prints an address like `https://random-words.trycloudflare.com`. Keep this window open; the address stops working when you close it, and changes every time.
3. Tell Zivara its public address. Edit `C:\Zivara\api\zivara-api.env` (as Administrator) and set, using your tunnel address:
   ```
   APP_PUBLIC_URL=https://random-words.trycloudflare.com
   APP_PUBLIC_API_URL=https://random-words.trycloudflare.com/api
   ```
   If you've filled in a site address under **Branding & email**, change it to the same address while testing.
4. Restart the API so it reads the change (PowerShell as Administrator):
   ```powershell
   Get-NetTCPConnection -LocalPort 8096 -State Listen | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }
   Start-ScheduledTask -TaskName "Zivara API"
   ```
   Wait about a minute until the site loads again.
5. Open `https://random-words.trycloudflare.com/admin/lti` and check that the five addresses on **LMS connections** now start with your tunnel address.

> Anyone with the tunnel address can reach your Zivara while it runs. Close the tunnel when you finish, and put the two settings back (or rerun `Deploy-Zivara.ps1`, which resets them).

For a real school, put Zivara on its own domain with an https certificate instead of a tunnel.

## 5. Moodle opens Zivara courses (LTI 1.3)

A free Moodle to test with is the **Moodle sandbox** at <https://sandbox.moodledemo.net/>. It's reset to empty every hour, so do the whole test in one go. The admin login is shown on its front page. Your school's own Moodle works the same way.

**In Moodle** (Site administration → Plugins → Activity modules → External tool → **Manage tools** → *configure a tool manually*):

| Moodle field | Value |
|---|---|
| Tool name | Zivara |
| Tool URL | **Tool URL** from Zivara's LMS connections page |
| LTI version | LTI 1.3 |
| Public key type | Keyset URL |
| Public keyset | **Public keyset (JWKS) URL** from Zivara |
| Initiate login URL | **Initiate login URL** from Zivara |
| Redirection URI(s) | **Redirection URI(s)** from Zivara |
| Supports Deep Linking (Content-Item Message) | ✓ ticked |
| Content Selection URL | **Deep Linking URL** from Zivara |
| Tool configuration usage | Show in activity chooser and as a preconfigured tool |
| IMS LTI Assignment and Grade Services | Use this service for grade sync and column management |
| Share launcher's name / email with tool | Always |

Save. In the list of tools, click the **details** icon on the Zivara tool and keep that window open: it shows the *Platform ID*, *Client ID*, *Deployment ID*, *Public keyset URL*, *Access token URL* and *Authentication request URL*.

**In Zivara** (as an administrator: **Integrations → LMS, LTI & xAPI → LMS connections → Add LMS**):
1. Choose **Moodle** and type the Moodle site address (for the sandbox: `https://sandbox.moodledemo.net`). The issuer and URLs fill in.
2. Paste the **Client ID** and **Deployment ID** from Moodle's details window and **Save**.

**Test it:**
1. In a Moodle course: **Add an activity → Zivara** (or External tool → Zivara) → **Select content**. Zivara's course picker opens; tick a course and click **Add to LMS**. Save the activity.
2. Open the activity as a Moodle **student** (in Moodle you can use *Log in as* or a second browser). The student lands in the Zivara course already signed in; the first launch creates their Zivara account and enrols them.
3. Complete a lesson in Zivara. In Moodle's **Grades** for that activity, the student's mark (course progress out of 100) appears. In Zivara, **LMS, LTI & xAPI → Grade return** shows what was sent and any error.

Canvas, Blackboard Learn and D2L Brightspace work the same way: create an LTI 1.3 developer key / tool registration with the five Zivara addresses, then add the LMS in Zivara with the preset for that LMS.

## 6. Zivara opens an outside LTI tool

To test without a real Turnitin or H5P.com account, use a free LTI test tool. Two options:

- **IMS LTI 1.3 Reference Implementation**, <https://lti-ri.imsglobal.org/> (free sign-up). You can create a test *tool* there.
- **saLTIre**, <https://saltire.lti.app/tool> (an LTI test tool by ceLTIc). It didn't respond while this guide was being written, so use the IMS one if it's down.

1. In Zivara (as an administrator): **LMS, LTI & xAPI → External tools → Add tool**. Enter the test tool's **login initiation URL** and **launch URL** (and redirect URI if it gives one). Save. Zivara shows a **Client ID** and **Deployment ID**.
2. In the test tool, register Zivara as the platform with: **Issuer**, **Authorization URL** and **Public keyset (JWKS) URL** (under *Details to give the tool provider*), plus the client ID and deployment ID from step 1.
3. As a teacher: **Add lesson → LTI tool**, pick the tool, save.
4. As a learner, open the lesson and click **Open here**. The test tool should show a valid launch, with the learner's role, name, email (if sharing is on), the course and any custom parameters you set.

## If something goes wrong

| Symptom | Likely cause |
|---|---|
| Moodle: "Invalid redirect URI" or the launch never arrives | A Zivara address was mistyped, or still says `localhost`. Repeat section 4 step 5. |
| Zivara: "Unknown platform" / 401 on launch | The client ID, issuer or deployment ID in Zivara doesn't match Moodle's details window. |
| Learner opens the activity but no grade in Moodle | "IMS LTI Assignment and Grade Services" isn't switched on for the tool, or the Access token URL is missing in Zivara. Check **Grade return** for the error. |
| xAPI package never completes | It doesn't send a *completed* or *passed* statement. Check **Learning records** to see what it sent. |
| Forwarding: "Last error" shows 401 | Wrong LRS key or secret. |

