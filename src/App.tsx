import { BrowserRouter } from 'react-router-dom'
import { DemoAuthProvider } from './context/DemoAuthProvider'
import { NotificationsProvider } from './context/NotificationsProvider'
import { AppRoutes } from './routes/AppRoutes'

function App() {
  return (
    <BrowserRouter>
      <DemoAuthProvider>
        <NotificationsProvider>
          <AppRoutes />
        </NotificationsProvider>
      </DemoAuthProvider>
    </BrowserRouter>
  )
}

export default App
