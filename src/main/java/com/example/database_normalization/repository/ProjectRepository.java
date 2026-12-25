package com.example.database_normalization.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.example.database_normalization.entity.Project;
import com.example.database_normalization.entity.User;

@Repository
public interface ProjectRepository extends JpaRepository<Project, Long> {

    Page<Project> findByTeamId(Long teamId, Pageable pageable);

    Page<Project> findByTeam_MembersContaining(User user, Pageable pageable);

}
