/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{js,jsx}"],
  theme: {
    extend: {
      fontFamily: {
        sans: ['"IBM Plex Sans"', 'system-ui', 'sans-serif'],
        display: ['"Bricolage Grotesque"', '"IBM Plex Sans"', 'system-ui', 'sans-serif'],
      },
      colors: {
        // Names kept from the original theme so every page picks up the new look.
        dna: {
          bg: '#0A1118',
          panel: '#101A24',
          raised: '#152230',
          panelBorder: '#1F2F3F',
          accent: '#3E6FE0',
          accentDark: '#2E58BD',
          accentSoft: '#8FB0FF',
        },
      },
      boxShadow: {
        glow: '0 24px 60px -24px rgba(62, 111, 224, 0.45)',
      },
    },
  },
  plugins: [],
}
