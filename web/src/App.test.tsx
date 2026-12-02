import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import App, { isAdminPath } from './App'

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

describe('App', () => {
  it('shows the help numbers as tap-to-call links on a public page', () => {
    renderAt('/')
    const help = screen.getByRole('navigation', { name: 'Get help now' })
    expect(help).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Call 911\s+Emergency/ })).toHaveAttribute('href', 'tel:911')
    expect(screen.getByRole('link', { name: /Call 988\s+Crisis line/ })).toHaveAttribute('href', 'tel:988')
    expect(screen.getByRole('link', { name: /Alzheimer's Association 24\/7 line\s+800-272-3900/ })).toHaveAttribute('href', 'tel:+18002723900')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Find dementia help near Columbus')
  })

  it('shows the help numbers on admin pages too, and asks the admin to sign in', async () => {
    renderAt('/admin')
    expect(await screen.findByRole('heading', { name: 'Admin sign-in' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Call 911\s+Emergency/ })).toBeInTheDocument()
  })

  it('says when a page does not exist', () => {
    renderAt('/nowhere')
    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })

  it('keeps the chosen text size on this device', async () => {
    const user = userEvent.setup()
    renderAt('/')
    await user.click(screen.getByRole('button', { name: 'Text size' }))
    await user.click(screen.getByRole('button', { name: 'Largest text' }))
    expect(document.documentElement.style.fontSize).toBe('150%')
    expect(screen.getByRole('button', { name: 'Largest text' })).toHaveAttribute('aria-pressed', 'true')
    expect(localStorage.getItem('dementiahelper.textSize')).toBe('largest')
  })

  it('sends only /admin to the signed-in app', () => {
    expect(isAdminPath('/admin')).toBe(true)
    expect(isAdminPath('/admin/review')).toBe(true)
    expect(isAdminPath('/administrator')).toBe(false)
    expect(isAdminPath('/')).toBe(false)
  })
})
