import { defineOverridesPreferences } from "@vben/preferences";
export const overridesPreferences = defineOverridesPreferences({
  app: {
    name: import.meta.env.VITE_APP_TITLE,
    defaultHomePath: "/technical-validation",
    enableCheckUpdates: false,
    enableRefreshToken: false,
    defaultAvatar: "/mes-mark.svg",
  },
  header: { height: 60 },
  sidebar: { width: 220, collapseWidth: 64 },
  tabbar: { height: 42, maxCount: 10, keepAlive: false },
  theme: {
    mode: "light",
    colorPrimary: "#3986FF",
    colorSuccess: "#16A34A",
    colorWarning: "#D97706",
    colorDestructive: "#DC2626",
    fontSize: 14,
  },
  logo: { source: "/mes-mark.svg", sourceDark: "/mes-mark.svg" },
  copyright: { enable: false },
});
