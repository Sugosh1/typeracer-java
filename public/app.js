(() => {
    "use strict";

    const TEST_DURATION_SEC = 60;
    const USERNAME_REGEX = /^[a-zA-Z0-9_-]{2,20}$/;

    // Views
    const views = {
        home: document.getElementById("view-home"),
        arena: document.getElementById("view-arena"),
        results: document.getElementById("view-results"),
        leaderboard: document.getElementById("view-leaderboard")
    };

    // Header & Nav
    const brandHomeBtn = document.getElementById("brand-home-btn");
    const navLeaderboardBtn = document.getElementById("nav-leaderboard-btn");

    // Home Elements
    const startForm = document.getElementById("start-form");
    const usernameInput = document.getElementById("username-input");
    const usernameFeedback = document.getElementById("username-feedback");
    const confirmUpdateWrap = document.getElementById("confirm-update-wrap");
    const confirmUpdateCheckbox = document.getElementById("confirm-update-checkbox");

    // Arena Elements
    const arenaUsernameEl = document.getElementById("arena-username");
    const diffPills = document.querySelectorAll(".diff-pill");
    const liveWpmEl = document.getElementById("live-wpm");
    const timerDisplayEl = document.getElementById("timer-display");
    const timerClockPieEl = document.getElementById("timer-clock-pie");
    const celebrationCanvas = document.getElementById("celebration-canvas");
    const arenaQuitBtn = document.getElementById("arena-quit-btn");
    const typingStage = document.getElementById("typing-stage");
    const typingInput = document.getElementById("typing-input");
    const wordsContainer = document.getElementById("words-container");
    const focusOverlay = document.getElementById("focus-overlay");
    const arenaStatusHint = document.getElementById("arena-status-hint");

    // Results Elements
    const resultDiffBadge = document.getElementById("result-difficulty-badge");
    const resultPlayerLabel = document.getElementById("result-player-label");
    const leaderboardStatusBanner = document.getElementById("leaderboard-status-banner");
    const resultWpmEl = document.getElementById("result-wpm");
    const resultAccuracyEl = document.getElementById("result-accuracy");
    const resultRawWpmEl = document.getElementById("result-raw-wpm");
    const resultCharsEl = document.getElementById("result-chars");
    const retypeBtn = document.getElementById("retype-btn");
    const resultsLeaderboardBtn = document.getElementById("results-leaderboard-btn");
    const quitHomeBtn = document.getElementById("quit-home-btn");

    // Leaderboard Elements
    const leaderboardBackBtn = document.getElementById("leaderboard-back-btn");
    const leaderboardTbody = document.getElementById("leaderboard-tbody");

    // Application State
    const state = {
        username: "",
        difficulty: "EASY",
        words: [],
        typedWords: [],
        currentWordIndex: 0,
        timerStarted: false,
        isFinished: false,
        startTimeMs: 0,
        timerInterval: null,
        isFetchingWords: false,
        correctKeystrokes: 0,
        incorrectKeystrokes: 0,
        totalKeystrokes: 0
    };

    // -------------------- NAVIGATION --------------------

    function showView(viewName) {
        Object.keys(views).forEach((key) => {
            views[key].classList.toggle("active", key === viewName);
        });
    }

    brandHomeBtn.addEventListener("click", () => {
        stopTimer();
        showView("home");
    });

    navLeaderboardBtn.addEventListener("click", () => {
        stopTimer();
        openLeaderboard();
    });

    leaderboardBackBtn.addEventListener("click", () => {
        showView("home");
    });

    resultsLeaderboardBtn.addEventListener("click", () => {
        openLeaderboard();
    });

    quitHomeBtn.addEventListener("click", () => {
        stopTimer();
        showView("home");
    });

    arenaQuitBtn.addEventListener("click", () => {
        stopTimer();
        showView("home");
    });

    // -------------------- HOME & USERNAME VALIDATION --------------------

    function setUsernameFeedback(message, type) {
        usernameFeedback.textContent = message;
        usernameFeedback.className = "input-feedback" + (type ? " " + type : "");
    }

    usernameInput.addEventListener("input", () => {
        confirmUpdateWrap.classList.add("hidden");
        confirmUpdateCheckbox.checked = false;
        setUsernameFeedback("", "");
    });

    async function validateUsernameWithServer(username) {
        if (!USERNAME_REGEX.test(username)) {
            setUsernameFeedback("Username must be 2-20 characters (letters, numbers, _ or -).", "error");
            confirmUpdateWrap.classList.add("hidden");
            return false;
        }

        try {
            const res = await fetch(`/api/check-username?username=${encodeURIComponent(username)}`);
            const data = await res.json();

            if (!data.valid) {
                setUsernameFeedback(data.message || "Invalid username.", "error");
                confirmUpdateWrap.classList.add("hidden");
                return false;
            }

            if (data.exists) {
                const bestWpm = data.existingBest ? data.existingBest.wpm : "";
                setUsernameFeedback(
                    `Username "${username}" is already on the leaderboard (Best: ${bestWpm} WPM).`,
                    "error"
                );
                confirmUpdateWrap.classList.remove("hidden");
                return confirmUpdateCheckbox.checked;
            }

            confirmUpdateWrap.classList.add("hidden");
            setUsernameFeedback("Username is available.", "success");
            return true;
        } catch (err) {
            setUsernameFeedback("Unable to reach Java server. Ensure MainServer is running.", "error");
            return false;
        }
    }

    startForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const candidate = usernameInput.value.trim();
        const ok = await validateUsernameWithServer(candidate);
        if (!ok) {
            usernameInput.focus();
            return;
        }
        state.username = candidate;
        await enterArena();
    });

    // -------------------- TYPING ARENA --------------------

    async function enterArena() {
        arenaUsernameEl.textContent = state.username;
        showView("arena");
        await resetArenaState();
    }

    async function resetArenaState() {
        stopTimer();
        state.words = [];
        state.typedWords = [];
        state.currentWordIndex = 0;
        state.timerStarted = false;
        state.isFinished = false;
        state.startTimeMs = 0;
        state.correctKeystrokes = 0;
        state.incorrectKeystrokes = 0;
        state.totalKeystrokes = 0;

        typingInput.value = "";
        typingInput.disabled = false;
        liveWpmEl.textContent = "0";
        timerDisplayEl.textContent = `${TEST_DURATION_SEC}s`;
        timerClockPieEl.style.setProperty("--clock-progress", "100");
        wordsContainer.style.transform = "translateY(0px)";
        arenaStatusHint.textContent = "Start typing to begin the 60-second countdown. Press Space to advance words.";

        diffPills.forEach((pill) => {
            pill.disabled = false;
            pill.classList.toggle("active", pill.dataset.difficulty === state.difficulty);
        });

        await fetchAndAppendWords(60);
        renderWords();
        focusTypingInput();
    }

    diffPills.forEach((pill) => {
        pill.addEventListener("click", async () => {
            if (state.timerStarted) {
                return;
            }
            const nextDiff = pill.dataset.difficulty;
            if (nextDiff === state.difficulty) {
                focusTypingInput();
                return;
            }
            state.difficulty = nextDiff;
            await resetArenaState();
        });
    });

    async function fetchAndAppendWords(count) {
        if (state.isFetchingWords) {
            return;
        }
        state.isFetchingWords = true;
        try {
            const res = await fetch(`/api/words?difficulty=${encodeURIComponent(state.difficulty)}&count=${count}`);
            const data = await res.json();
            if (Array.isArray(data.words)) {
                const startIdx = state.words.length;
                state.words.push(...data.words);
                for (let i = startIdx; i < state.words.length; i++) {
                    state.typedWords[i] = "";
                }
            }
        } catch (err) {
            arenaStatusHint.textContent = "Error loading words from Java server.";
        } finally {
            state.isFetchingWords = false;
        }
    }

    function renderWords() {
        wordsContainer.innerHTML = "";
        state.words.forEach((word, wIdx) => {
            const wordSpan = document.createElement("span");
            wordSpan.className = "word";
            wordSpan.dataset.index = String(wIdx);

            const typed = state.typedWords[wIdx] || "";
            const isActive = wIdx === state.currentWordIndex;
            if (isActive) {
                wordSpan.classList.add("active");
            }

            const maxLen = Math.max(word.length, typed.length);
            for (let cIdx = 0; cIdx < maxLen; cIdx++) {
                const charSpan = document.createElement("span");
                charSpan.className = "char";

                if (cIdx < word.length) {
                    charSpan.textContent = word[cIdx];
                    if (cIdx < typed.length) {
                        charSpan.classList.add(typed[cIdx] === word[cIdx] ? "correct" : "incorrect");
                    }
                } else {
                    charSpan.textContent = typed[cIdx];
                    charSpan.classList.add("extra");
                }

                if (isActive && cIdx === typed.length) {
                    charSpan.classList.add("caret-target");
                }
                wordSpan.appendChild(charSpan);
            }

            if (isActive && typed.length >= maxLen) {
                wordSpan.classList.add("at-end");
            }

            wordsContainer.appendChild(wordSpan);
        });

        scrollActiveWordIntoView();
    }

    function updateActiveWordElement() {
        const wIdx = state.currentWordIndex;
        const wordEl = wordsContainer.querySelector(`.word[data-index="${wIdx}"]`);
        if (!wordEl) {
            renderWords();
            return;
        }

        const word = state.words[wIdx];
        const typed = state.typedWords[wIdx] || "";
        const maxLen = Math.max(word.length, typed.length);

        wordEl.innerHTML = "";
        wordEl.classList.add("active");
        wordEl.classList.toggle("at-end", typed.length >= maxLen);

        for (let cIdx = 0; cIdx < maxLen; cIdx++) {
            const charSpan = document.createElement("span");
            charSpan.className = "char";

            if (cIdx < word.length) {
                charSpan.textContent = word[cIdx];
                if (cIdx < typed.length) {
                    charSpan.classList.add(typed[cIdx] === word[cIdx] ? "correct" : "incorrect");
                }
            } else {
                charSpan.textContent = typed[cIdx];
                charSpan.classList.add("extra");
            }

            if (cIdx === typed.length) {
                charSpan.classList.add("caret-target");
            }
            wordEl.appendChild(charSpan);
        }

        scrollActiveWordIntoView();
    }

    function scrollActiveWordIntoView() {
        const activeEl = wordsContainer.querySelector(`.word[data-index="${state.currentWordIndex}"]`);
        if (!activeEl) {
            return;
        }
        const lineHeight = activeEl.offsetHeight || 56;
        const offsetTop = activeEl.offsetTop;
        const shift = Math.max(0, offsetTop - lineHeight);
        wordsContainer.style.transform = `translateY(-${shift}px)`;
    }

    function triggerErrorFeedback() {
        wordsContainer.classList.remove("shake-error");
        void wordsContainer.offsetWidth;
        wordsContainer.classList.add("shake-error");

        if (typeof navigator !== "undefined" && typeof navigator.vibrate === "function") {
            navigator.vibrate(50);
        }
    }

    function focusTypingInput() {
        if (state.isFinished) {
            return;
        }
        typingInput.focus({ preventScroll: true });
        focusOverlay.classList.add("hidden");
    }

    typingStage.addEventListener("click", focusTypingInput);
    typingStage.addEventListener("touchend", (e) => {
        if (e.target !== typingInput) {
            e.preventDefault();
            focusTypingInput();
        }
    });

    typingInput.addEventListener("focus", () => {
        focusOverlay.classList.add("hidden");
    });

    typingInput.addEventListener("blur", () => {
        if (!state.isFinished && views.arena.classList.contains("active")) {
            focusOverlay.classList.remove("hidden");
        }
    });

    typingInput.addEventListener("keydown", (e) => {
        if (state.isFinished) {
            e.preventDefault();
            return;
        }

        // Prevent Ctrl/Cmd+V paste cheating
        if ((e.ctrlKey || e.metaKey) && (e.key || "").toLowerCase() === "v") {
            e.preventDefault();
            return;
        }

        if (e.key === " ") {
            e.preventDefault();
            handleSpaceAdvance();
        }
    });

    typingInput.addEventListener("input", (e) => {
        if (state.isFinished) {
            return;
        }

        const rawVal = e.target.value;
        const hasSpace = /\s/.test(rawVal);
        const cleanVal = hasSpace ? rawVal.replace(/\s+/g, "") : rawVal;

        if (!state.timerStarted && cleanVal.length > 0) {
            startTimer();
        }

        const prevTyped = state.typedWords[state.currentWordIndex] || "";
        const targetWord = state.words[state.currentWordIndex] || "";

        if (cleanVal.length > prevTyped.length) {
            const addedSlice = cleanVal.slice(prevTyped.length);
            for (let i = 0; i < addedSlice.length; i++) {
                const pos = prevTyped.length + i;
                const typedChar = addedSlice[i];
                state.totalKeystrokes++;
                if (pos < targetWord.length && typedChar === targetWord[pos]) {
                    state.correctKeystrokes++;
                } else {
                    state.incorrectKeystrokes++;
                    triggerErrorFeedback();
                }
            }
        }

        state.typedWords[state.currentWordIndex] = cleanVal;
        updateActiveWordElement();
        updateLiveWpm();

        if (hasSpace) {
            typingInput.value = "";
            handleSpaceAdvance();
        }
    });

    function handleSpaceAdvance() {
        const currentTyped = state.typedWords[state.currentWordIndex] || "";
        if (currentTyped.length === 0) {
            return;
        }

        const targetWord = state.words[state.currentWordIndex] || "";
        const hasMistake = currentTyped !== targetWord;

        state.totalKeystrokes++;
        if (hasMistake) {
            state.incorrectKeystrokes++;
        } else {
            state.correctKeystrokes++;
        }

        const prevWordEl = wordsContainer.querySelector(`.word[data-index="${state.currentWordIndex}"]`);
        if (prevWordEl) {
            prevWordEl.classList.remove("active", "at-end");
            const caretTarget = prevWordEl.querySelector(".caret-target");
            if (caretTarget) {
                caretTarget.classList.remove("caret-target");
            }
        }

        state.currentWordIndex++;
        typingInput.value = "";
        updateActiveWordElement();
        updateLiveWpm();

        if (state.words.length - state.currentWordIndex < 25) {
            fetchAndAppendWords(40).then(() => {
                // Append newly fetched words without resetting scroll/current word
                const existingCount = wordsContainer.children.length;
                for (let i = existingCount; i < state.words.length; i++) {
                    const wordSpan = document.createElement("span");
                    wordSpan.className = "word";
                    wordSpan.dataset.index = String(i);
                    for (const ch of state.words[i]) {
                        const charSpan = document.createElement("span");
                        charSpan.className = "char";
                        charSpan.textContent = ch;
                        wordSpan.appendChild(charSpan);
                    }
                    wordsContainer.appendChild(wordSpan);
                }
            });
        }
    }

    function startTimer() {
        state.timerStarted = true;
        state.startTimeMs = Date.now();
        arenaStatusHint.textContent = "Timer running. Keep your eyes on the highlighted word.";

        diffPills.forEach((pill) => {
            pill.disabled = true;
        });

        state.timerInterval = setInterval(() => {
            const elapsedSec = (Date.now() - state.startTimeMs) / 1000;
            const remaining = Math.max(0, TEST_DURATION_SEC - elapsedSec);
            const displaySec = Math.ceil(remaining);
            const progressPct = (remaining / TEST_DURATION_SEC) * 100;

            timerDisplayEl.textContent = `${displaySec}s`;
            timerClockPieEl.style.setProperty("--clock-progress", progressPct.toFixed(2));
            updateLiveWpm();

            if (remaining <= 0) {
                finishTest();
            }
        }, 50);
    }

    function stopTimer() {
        if (state.timerInterval) {
            clearInterval(state.timerInterval);
            state.timerInterval = null;
        }
    }

    function updateLiveWpm() {
        if (!state.timerStarted) {
            liveWpmEl.textContent = "0";
            return;
        }
        const elapsedMin = Math.max((Date.now() - state.startTimeMs) / 60000, 1 / 60);
        const wpm = Math.round((state.correctKeystrokes / 5) / elapsedMin);
        liveWpmEl.textContent = String(wpm);
    }

    // -------------------- RESULTS & SUBMISSION --------------------

    async function finishTest() {
        stopTimer();
        state.isFinished = true;
        typingInput.disabled = true;
        focusOverlay.classList.add("hidden");

        const payload = {
            username: state.username,
            difficulty: state.difficulty,
            correctChars: state.correctKeystrokes,
            incorrectChars: state.incorrectKeystrokes,
            totalChars: state.totalKeystrokes,
            durationSeconds: TEST_DURATION_SEC
        };

        showView("results");
        resultDiffBadge.textContent = state.difficulty;
        resultPlayerLabel.textContent = `Player: ${state.username}`;
        leaderboardStatusBanner.classList.remove("record-broken");
        leaderboardStatusBanner.textContent = "Submitting verified metrics to Java backend...";

        try {
            const res = await fetch("/api/submit-score", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload)
            });
            const data = await res.json();

            if (!res.ok) {
                leaderboardStatusBanner.textContent = data.error || "Score submission failed.";
                return;
            }

            resultWpmEl.textContent = Number(data.wpm).toFixed(1);
            resultAccuracyEl.textContent = `${Number(data.accuracy).toFixed(1)}%`;
            resultRawWpmEl.textContent = Number(data.rawWpm).toFixed(1);
            resultCharsEl.textContent = `${data.correctChars} / ${data.incorrectChars} / ${data.totalChars}`;

            if (data.rank === 1 && data.personalBestUpdated) {
                leaderboardStatusBanner.classList.add("record-broken");
                leaderboardStatusBanner.textContent = "NEW #1 RECORD — You are the fastest typist on the Leaderboard!";
                launchRecordCelebration();
            } else if (data.madeTopTen && data.personalBestUpdated) {
                leaderboardStatusBanner.textContent = `New Personal Best — Ranked #${data.rank} on the Top 10 Leaderboard.`;
            } else if (data.madeTopTen) {
                leaderboardStatusBanner.textContent = `Ranked #${data.rank} on the Leaderboard (your previous personal best remains higher).`;
            } else {
                leaderboardStatusBanner.textContent = "Run recorded. Keep practicing to break into the Top 10 Leaderboard.";
            }
        } catch (err) {
            leaderboardStatusBanner.textContent = "Network error communicating with Java backend.";
        }
    }

    function launchRecordCelebration() {
        if (!celebrationCanvas) {
            return;
        }
        const ctx = celebrationCanvas.getContext("2d");
        if (!ctx) {
            return;
        }

        celebrationCanvas.width = window.innerWidth;
        celebrationCanvas.height = window.innerHeight;

        const colors = ["#F5C518", "#FFD633", "#E2E4E9", "#646669"];
        const particles = Array.from({ length: 90 }, () => ({
            x: celebrationCanvas.width * (0.2 + Math.random() * 0.6),
            y: celebrationCanvas.height * 0.38,
            vx: (Math.random() - 0.5) * 12,
            vy: -Math.random() * 11 - 4,
            size: Math.random() * 6 + 4,
            color: colors[Math.floor(Math.random() * colors.length)],
            rotation: Math.random() * Math.PI * 2,
            vr: (Math.random() - 0.5) * 0.25,
            alpha: 1
        }));

        const startTime = performance.now();
        const durationMs = 2800;

        function frame(now) {
            const elapsed = now - startTime;
            ctx.clearRect(0, 0, celebrationCanvas.width, celebrationCanvas.height);

            let anyVisible = false;
            for (const p of particles) {
                p.vy += 0.32;
                p.x += p.vx;
                p.y += p.vy;
                p.rotation += p.vr;
                p.alpha = Math.max(0, 1 - elapsed / durationMs);

                if (p.alpha > 0.01 && p.y < celebrationCanvas.height + 20) {
                    anyVisible = true;
                    ctx.save();
                    ctx.globalAlpha = p.alpha;
                    ctx.translate(p.x, p.y);
                    ctx.rotate(p.rotation);
                    ctx.fillStyle = p.color;
                    ctx.fillRect(-p.size / 2, -p.size / 2, p.size, p.size * 0.6);
                    ctx.restore();
                }
            }

            if (anyVisible && elapsed < durationMs) {
                requestAnimationFrame(frame);
            } else {
                ctx.clearRect(0, 0, celebrationCanvas.width, celebrationCanvas.height);
            }
        }

        requestAnimationFrame(frame);
    }

    retypeBtn.addEventListener("click", async () => {
        await enterArena();
    });

    // -------------------- LEADERBOARD --------------------

    async function openLeaderboard() {
        showView("leaderboard");
        leaderboardTbody.innerHTML = `<tr><td colspan="5" class="empty-row">Loading leaderboard...</td></tr>`;

        try {
            const res = await fetch("/api/leaderboard");
            const data = await res.json();
            const entries = Array.isArray(data.entries) ? data.entries : [];

            if (entries.length === 0) {
                leaderboardTbody.innerHTML = `<tr><td colspan="5" class="empty-row">No scores recorded yet. Be the first to set a record.</td></tr>`;
                return;
            }

            leaderboardTbody.innerHTML = "";
            entries.forEach((entry, idx) => {
                const rank = idx + 1;
                const tr = document.createElement("tr");

                const rankTd = document.createElement("td");
                rankTd.className = "rank-cell" + (rank === 1 ? " rank-top-1" : "");
                rankTd.textContent = `#${rank}`;

                const userTd = document.createElement("td");
                userTd.textContent = entry.username;

                const wpmTd = document.createElement("td");
                wpmTd.className = "wpm-cell";
                wpmTd.textContent = Number(entry.wpm).toFixed(1);

                const accTd = document.createElement("td");
                accTd.textContent = `${Number(entry.accuracy).toFixed(1)}%`;

                const diffTd = document.createElement("td");
                const diffBadge = document.createElement("span");
                diffBadge.className = "badge " + (entry.difficulty === "HARD" ? "badge-accent" : "badge-muted");
                diffBadge.textContent = entry.difficulty;
                diffTd.appendChild(diffBadge);

                tr.append(rankTd, userTd, wpmTd, accTd, diffTd);
                leaderboardTbody.appendChild(tr);
            });
        } catch (err) {
            leaderboardTbody.innerHTML = `<tr><td colspan="5" class="empty-row">Failed to load leaderboard from Java server.</td></tr>`;
        }
    }
})();
