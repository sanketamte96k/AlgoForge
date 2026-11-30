import type { LucideIcon } from 'lucide-react'

export type NavSection =
  | 'Terminal'
  | 'Research & Testing'
  | 'Execution'
  | 'Portfolio & Risk'
  | 'System'

export interface NavItem {
  id: string
  label: string
  path: string
  icon: LucideIcon
  section: NavSection
  description: string
  badge?: string
}
