import {
  Chart, CategoryScale, LinearScale, BarElement, PointElement, LineElement,
  ArcElement, Tooltip, Legend, Filler
} from 'chart.js'

Chart.register(CategoryScale, LinearScale, BarElement, PointElement, LineElement,
  ArcElement, Tooltip, Legend, Filler)

Chart.defaults.color = '#8fa3bf'
Chart.defaults.borderColor = 'rgba(43,58,82,.6)'
Chart.defaults.font.family = '-apple-system, "Segoe UI", Roboto, sans-serif'

export const COLORS = {
  blue: '#3ba0ff',
  green: '#37d399',
  red: '#ff6b72',
  amber: '#ffc76b',
  violet: '#a78bfa',
  cyan: '#22d3ee'
}

export const alpha = (hex, a) => {
  const n = parseInt(hex.slice(1), 16)
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`
}

export const baseOptions = (extra = {}) => ({
  responsive: true,
  maintainAspectRatio: false,
  plugins: {
    legend: { labels: { boxWidth: 12, usePointStyle: true } },
    tooltip: {
      backgroundColor: '#0e1420',
      borderColor: '#2b3a52',
      borderWidth: 1,
      padding: 10
    }
  },
  scales: {
    x: { grid: { display: false } },
    y: { beginAtZero: true }
  },
  ...extra
})
