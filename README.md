# AlgoForge

> **React + TypeScript + Vite Frontend**

AlgoForge is a modern frontend application built with **React, TypeScript, and Vite**, providing a fast development experience with **Hot Module Replacement (HMR)** and code-quality checks through **Oxlint**.

## 🛠️ Tech Stack

![React](https://img.shields.io/badge/React-20232A?style=for-the-badge&logo=react&logoColor=61DAFB)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?style=for-the-badge&logo=typescript&logoColor=white)
![Vite](https://img.shields.io/badge/Vite-646CFF?style=for-the-badge&logo=vite&logoColor=white)
![Oxlint](https://img.shields.io/badge/Oxlint-412991?style=for-the-badge)

## ✨ Highlights

- ⚛️ **React** — Component-based frontend development
- 🔷 **TypeScript** — Type-safe application development
- ⚡ **Vite** — Fast development server and build tooling
- 🔥 **HMR** — Instant development updates without full page reloads
- 🧹 **Oxlint** — Fast JavaScript and TypeScript linting
- 📦 **Modern Tooling** — Vite-based frontend workflow

## 🚀 Getting Started

### Prerequisites

Make sure you have **Node.js** and **npm** installed.

### Installation

```bash
git clone https://github.com/sanketamte96k/AlgoForge.git
cd AlgoForge
npm install
```

### Development

Start the development server:

```bash
npm run dev
```

Vite will start the application with Hot Module Replacement enabled.

### Production Build

Create a production build:

```bash
npm run build
```

### Linting

Run Oxlint:

```bash
npm run lint
```

## ⚛️ React Plugin

Vite supports the official React plugins:

- [`@vitejs/plugin-react`](https://github.com/vitejs/vite-plugin-react) — React support using Oxc
- [`@vitejs/plugin-react-swc`](https://github.com/vitejs/vite-plugin-react-swc) — React support using SWC

## 🧠 React Compiler

The React Compiler is **not enabled by default** because of its impact on development and build performance.

For installation and configuration, see the [React Compiler documentation](https://react.dev/learn/react-compiler/installation).

## 🧹 Oxlint

For production applications, Oxlint can be extended with type-aware linting rules and additional React/TypeScript rules.

Example configuration:

```json
{
  "$schema": "./node_modules/oxlint/configuration_schema.json",
  "plugins": ["react", "typescript", "oxc"],
  "options": {
    "typeAware": true
  },
  "rules": {
    "react/rules-of-hooks": "error",
    "react/only-export-components": [
      "warn",
      {
        "allowConstantExport": true
      }
    ]
  }
}
```

See the [Oxlint documentation](https://oxc.rs/docs/guide/usage/linter/rules) for available rules.

## 📄 License

This project is maintained as part of the AlgoForge development project.
