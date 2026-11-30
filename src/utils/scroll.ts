export function scrollMainToTop(): void {
  const container = document.getElementById('main-scroll-container')
  if (container) {
    container.scrollTo({ top: 0, behavior: 'smooth' })
    return
  }
  window.scrollTo({ top: 0, behavior: 'smooth' })
}
