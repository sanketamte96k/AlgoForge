import { BrowserRouter } from 'react-router-dom'
import { DemoAuthProvider } from './context/DemoAuthProvider'
import { AppRoutes } from './routes/AppRoutes'

function App() {
  return (
    <BrowserRouter>
      <DemoAuthProvider>
        <AppRoutes />
      </DemoAuthProvider>
    </BrowserRouter>
  )
}

export default App
