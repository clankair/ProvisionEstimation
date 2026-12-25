<template>
  <router-view />
</template>

<script setup>
import { onMounted } from 'vue'
import { restoreSession } from './store/auth'

onMounted(() => {
  restoreSession()
})
</script>
