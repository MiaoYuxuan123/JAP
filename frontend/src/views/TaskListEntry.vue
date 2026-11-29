<template>
  <AdminTasksView v-if="auth.user?.role === 'admin'" />
  <CreatorTasksView v-else-if="auth.user?.canCreateTask" />
  <ParticipantTasksView v-else />
</template>

<script setup>
import { useAuthStore } from '../stores/auth'
import CreatorTasksView from './creator/CreatorTasksView.vue'
import ParticipantTasksView from './participant/ParticipantTasksView.vue'
import AdminTasksView from './admin/AdminTasksView.vue'

const auth = useAuthStore()
</script>
