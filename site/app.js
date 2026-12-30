(function () {
  "use strict";

  const root = document.documentElement;
  const themeBtn = document.getElementById("theme-toggle");
  const storageKey = "passerelle-site-theme";

  function applyTheme(theme) {
    if (theme === "dark" || theme === "light") {
      root.setAttribute("data-theme", theme);
    } else {
      root.removeAttribute("data-theme");
    }
    if (themeBtn) {
      const isDark =
        theme === "dark" ||
        (!theme && window.matchMedia("(prefers-color-scheme: dark)").matches);
      const isEn = root.getAttribute("lang") === "en";
      const label = isEn
        ? isDark
          ? "Switch to light theme"
          : "Switch to dark theme"
        : isDark
          ? "Passer au thème clair"
          : "Passer au thème sombre";
      const title = isEn
        ? isDark
          ? "Light theme"
          : "Dark theme"
        : isDark
          ? "Thème clair"
          : "Thème sombre";
      themeBtn.setAttribute("aria-label", label);
      themeBtn.setAttribute("title", title);
      const sun = themeBtn.querySelector(".icon-sun");
      const moon = themeBtn.querySelector(".icon-moon");
      if (sun && moon) {
        sun.style.display = isDark ? "block" : "none";
        moon.style.display = isDark ? "none" : "block";
      }
    }
  }

  const savedTheme = localStorage.getItem(storageKey);
  applyTheme(savedTheme);

  if (themeBtn) {
    themeBtn.addEventListener("click", function () {
      const current = root.getAttribute("data-theme");
      const prefersDark = window.matchMedia("(prefers-color-scheme: dark)").matches;
      const isDark = current === "dark" || (!current && prefersDark);
      const next = isDark ? "light" : "dark";
      localStorage.setItem(storageKey, next);
      applyTheme(next);
    });
  }

  // Persist explicit language choice when user clicks the FR/EN switcher
  document.querySelectorAll(".lang-btn").forEach((link) => {
    link.addEventListener("click", function () {
      const targetLang = link.getAttribute("hreflang");
      if (targetLang === "fr" || targetLang === "en") {
        try {
          localStorage.setItem("passerelle-site-lang", targetLang);
        } catch (e) {}
      }
    });
  });

  // Mobile navigation
  const menuBtn = document.getElementById("mobile-menu-toggle");
  const navLinks = document.getElementById("primary-nav");
  if (menuBtn && navLinks) {
    menuBtn.addEventListener("click", function () {
      const isOpen = navLinks.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", String(isOpen));
    });
  }

  // Keep active nav link in sync with selected section / hash / scroll on home pages
  if (navLinks) {
    const allNavAnchors = Array.from(navLinks.querySelectorAll("a"));
    const sectionItems = allNavAnchors
      .map((anchor) => {
        const href = anchor.getAttribute("href") || "";
        const hashIdx = href.indexOf("#");
        if (hashIdx === -1) return null;
        const id = href.slice(hashIdx + 1);
        const section = id ? document.getElementById(id) : null;
        return section ? { anchor, id, section } : null;
      })
      .filter(Boolean);

    function setActiveSection(targetId) {
      sectionItems.forEach((item) => {
        item.anchor.classList.toggle("active", item.id === targetId);
      });
    }

    allNavAnchors.forEach((anchor) => {
      anchor.addEventListener("click", function () {
        if (menuBtn && navLinks.classList.contains("open")) {
          navLinks.classList.remove("open");
          menuBtn.setAttribute("aria-expanded", "false");
        }
        const match = sectionItems.find((item) => item.anchor === anchor);
        if (match) {
          setActiveSection(match.id);
        }
      });
    });

    if (sectionItems.length) {
      let manualLockUntil = 0;

      sectionItems.forEach((item) => {
        item.anchor.addEventListener("click", function () {
          manualLockUntil = Date.now() + 900;
        });
      });

      function syncFromHashOrScroll(forceHash) {
        const hashId = window.location.hash.replace(/^#/, "");
        if (forceHash && sectionItems.some((item) => item.id === hashId)) {
          manualLockUntil = Date.now() + 900;
          setActiveSection(hashId);
          return;
        }
        if (Date.now() < manualLockUntil) return;

        const atBottom =
          window.innerHeight + window.scrollY >=
          document.documentElement.scrollHeight - 40;
        if (atBottom) {
          setActiveSection(sectionItems[sectionItems.length - 1].id);
          return;
        }

        const probeY = window.scrollY + 140;
        let current = sectionItems[0];
        for (const item of sectionItems) {
          if (item.section.offsetTop <= probeY) {
            current = item;
          }
        }
        setActiveSection(current.id);
      }

      window.addEventListener("hashchange", () => syncFromHashOrScroll(true));
      window.addEventListener("scroll", () => syncFromHashOrScroll(false), {
        passive: true,
      });
      syncFromHashOrScroll(true);
    }
  }

  // Screenshots filter + Lightbox
  const filterButtons = Array.from(document.querySelectorAll("[data-filter]"));
  const shotCards = Array.from(document.querySelectorAll(".shot-card"));

  function visibleCards() {
    return shotCards.filter((card) => !card.hidden);
  }

  filterButtons.forEach((btn) => {
    btn.addEventListener("click", function () {
      const filter = btn.getAttribute("data-filter");
      filterButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      shotCards.forEach((card) => {
        const category = card.getAttribute("data-category");
        card.hidden = filter !== "all" && category !== filter;
      });
    });
  });

  const lightbox = document.getElementById("lightbox");
  if (lightbox) {
    const lbImg = document.getElementById("lightbox-img");
    const lbTitle = document.getElementById("lightbox-title");
    const lbDesc = document.getElementById("lightbox-desc");
    const lbPrev = document.getElementById("lightbox-prev");
    const lbNext = document.getElementById("lightbox-next");
    const lbClose = document.getElementById("lightbox-close");
    let currentIndex = -1;

    function showSlide(index) {
      const cards = visibleCards();
      if (!cards.length) return;
      currentIndex = (index + cards.length) % cards.length;
      const card = cards[currentIndex];
      const img = card.querySelector("img");
      const title = card.querySelector("h2");
      const desc = card.querySelector("p");
      if (lbImg && img) {
        lbImg.src = img.src;
        lbImg.alt = img.alt;
      }
      if (lbTitle && title) lbTitle.textContent = title.textContent;
      if (lbDesc && desc) lbDesc.textContent = desc.textContent;
    }

    function openLightbox(card) {
      const cards = visibleCards();
      const idx = cards.indexOf(card);
      if (idx === -1) return;
      showSlide(idx);
      lightbox.classList.add("open");
      lightbox.setAttribute("aria-hidden", "false");
      document.body.style.overflow = "hidden";
      if (lbClose) lbClose.focus();
    }

    function closeLightbox() {
      lightbox.classList.remove("open");
      lightbox.setAttribute("aria-hidden", "true");
      document.body.style.overflow = "";
    }

    shotCards.forEach((card) => {
      const trigger = card.querySelector(".shot-media");
      if (trigger) {
        trigger.addEventListener("click", () => openLightbox(card));
      }
    });

    if (lbPrev) lbPrev.addEventListener("click", () => showSlide(currentIndex - 1));
    if (lbNext) lbNext.addEventListener("click", () => showSlide(currentIndex + 1));
    if (lbClose) lbClose.addEventListener("click", closeLightbox);

    lightbox.addEventListener("click", (e) => {
      if (e.target === lightbox) closeLightbox();
    });

    document.addEventListener("keydown", (e) => {
      if (!lightbox.classList.contains("open")) return;
      if (e.key === "Escape") closeLightbox();
      if (e.key === "ArrowLeft") showSlide(currentIndex - 1);
      if (e.key === "ArrowRight") showSlide(currentIndex + 1);
    });
  }
})();
