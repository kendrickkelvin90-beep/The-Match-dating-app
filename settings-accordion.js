(() => {
  "use strict";

  const sectionIds = [
    "settingsAccountCard",
    "pushNotificationSettingsCard",
    "settingsPrivacyCard",
    "settingsPaymentsCard",
    "settingsSupportCard",
    "settingsAboutCard"
  ];

  function initialiseSettingsAccordion() {
    const settings = document.getElementById("settings");
    if (!settings || settings.dataset.accordionReady === "true") return;

    sectionIds.forEach((id) => {
      const card = settings.querySelector("#" + id);
      const heading = card?.querySelector(":scope > h3");
      if (!card || !heading) return;

      // Hide existing child nodes only. No controls are recreated, moved,
      // disabled, or detached; their original IDs and event handlers remain.
      card.classList.add("settings-accordion-collapsed");
      heading.setAttribute("role", "button");
      heading.setAttribute("tabindex", "0");
      heading.setAttribute("aria-expanded", "false");

      const toggle = () => {
        const collapsed = card.classList.toggle("settings-accordion-collapsed");
        heading.setAttribute("aria-expanded", String(!collapsed));
      };

      heading.addEventListener("click", toggle);
      heading.addEventListener("keydown", (event) => {
        if (event.key !== "Enter" && event.key !== " ") return;
        event.preventDefault();
        toggle();
      });
    });

    // Account actions are intentionally never included in the accordion.
    settings.dataset.accordionReady = "true";
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initialiseSettingsAccordion, { once: true });
  } else {
    initialiseSettingsAccordion();
  }
})();
