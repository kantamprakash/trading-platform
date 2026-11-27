export const inr = (n: number, digits = 0) =>
  n.toLocaleString('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  })

export const signClass = (n: number) => (n > 0 ? 'up' : n < 0 ? 'down' : '')
