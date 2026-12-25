import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  AccountStatus, AdminDashboard, InstructorDashboard, LearnerDashboard, MenuModule, MenuSection, Permission, Role,
  RoleDetail, Submodule, User, Profile, UserDetail, LoginEvent, Page,
} from '../core/models';

/** Users, roles & permissions, menus and dashboards. */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private api = inject(ApiService);

  // dashboards
  learnerDashboard() { return this.api.get<LearnerDashboard>('/dashboard/learner'); }
  instructorDashboard() { return this.api.get<InstructorDashboard>('/dashboard/instructor'); }
  adminDashboard() { return this.api.get<AdminDashboard>('/dashboard/admin'); }

  // users
  users(opts: { q?: string; role?: string; status?: string; page?: number; size?: number } = {}) { return this.api.get<Page<User>>('/users', { ...opts }); }
  setUserRoles(id: number, ids: number[]) { return this.api.put<User>(`/users/${id}/roles`, { ids }); }
  setUserStatus(id: number, status: AccountStatus) { return this.api.put<User>(`/users/${id}/status`, { status }); }
  createUser(body: { fullName: string; email: string; password: string | null; roleIds: number[]; sendWelcomeEmail?: boolean }) {
    return this.api.post<{ user: Profile; temporaryPassword: string | null }>('/users', body);
  }
  updateUser(id: number, body: { fullName: string; email: string; headline: string | null; phone: string | null }) {
    return this.api.put<Profile>(`/users/${id}`, body);
  }
  deletionCheck(id: number) { return this.api.get<{ deletable: boolean; blockers: Record<string, number>; message: string | null }>(`/users/${id}/deletion-check`); }
  deleteUser(id: number) { return this.api.delete(`/users/${id}`); }
  resetPassword(id: number, newPassword: string | null) {
    return this.api.put<{ temporaryPassword: string | null }>(`/users/${id}/password`, { newPassword });
  }
  userDetail(id: number) { return this.api.get<UserDetail>(`/users/${id}/details`); }
  userLogins(id: number, page = 0, size = 20) { return this.api.get<Page<LoginEvent>>(`/users/${id}/logins`, { page, size }); }
  signOutEverywhere(id: number) { return this.api.delete(`/users/${id}/sessions`); }

  // roles & permissions
  roles() { return this.api.get<Role[]>('/roles'); }
  role(id: number) { return this.api.get<RoleDetail>(`/roles/${id}`); }
  saveRole(body: { name: string; level: string; description: string | null }, id?: number) {
    return id ? this.api.put<RoleDetail>(`/roles/${id}`, body) : this.api.post<RoleDetail>('/roles', body);
  }
  deleteRole(id: number) { return this.api.delete(`/roles/${id}`); }
  setRolePermissions(id: number, ids: number[]) { return this.api.put<RoleDetail>(`/roles/${id}/permissions`, { ids }); }
  setRoleMenus(id: number, ids: number[]) { return this.api.put<RoleDetail>(`/roles/${id}/menus`, { ids }); }
  permissions() { return this.api.get<Permission[]>('/permissions'); }

  // menus
  menuTree() { return this.api.get<MenuSection[]>('/menus'); }
  saveSection(body: Partial<MenuSection>, id?: number) {
    return id ? this.api.put<MenuSection>(`/menus/sections/${id}`, body) : this.api.post<MenuSection>('/menus/sections', body);
  }
  deleteSection(id: number) { return this.api.delete(`/menus/sections/${id}`); }
  saveModule(body: Partial<MenuModule>, id?: number) {
    return id ? this.api.put<MenuModule>(`/menus/modules/${id}`, body) : this.api.post<MenuModule>('/menus/modules', body);
  }
  deleteModule(id: number) { return this.api.delete(`/menus/modules/${id}`); }
  saveSubmodule(body: Partial<Submodule>, id?: number) {
    return id ? this.api.put<Submodule>(`/menus/submodules/${id}`, body) : this.api.post<Submodule>('/menus/submodules', body);
  }
  deleteSubmodule(id: number) { return this.api.delete(`/menus/submodules/${id}`); }
}
