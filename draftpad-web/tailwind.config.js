/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        paper: {
          bg: 'var(--bg)',
          surface: 'var(--surface)',
          'surface-low': 'var(--surface-low)',
          'surface-mid': 'var(--surface-mid)',
          'surface-high': 'var(--surface-high)',
          outline: 'var(--outline)',
          'outline-soft': 'var(--outline-soft)',
        },
        ink: {
          primary: 'var(--primary)',
          'on-primary': 'var(--on-primary)',
          'primary-soft': 'var(--primary-container)',
          'on-primary-soft': 'var(--on-primary-container)',
          secondary: 'var(--secondary)',
          accent: 'var(--tertiary)',
          'accent-soft': 'var(--tertiary-container)',
          'on-accent-soft': 'var(--on-tertiary-container)',
          text: 'var(--text)',
          subtle: 'var(--subtle)',
          error: 'var(--error)',
          'error-soft': 'var(--error-container)',
        },
      },
      fontFamily: {
        display: ['"Fraunces"', 'Georgia', 'serif'],
        sans: ['"Plus Jakarta Sans"', 'system-ui', '-apple-system', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'SFMono-Regular', 'monospace'],
      },
    },
  },
  plugins: [],
};
