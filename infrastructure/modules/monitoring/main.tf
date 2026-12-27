locals {
  common_tags = merge(var.tags, { Module = "monitoring" })
}

resource "aws_sns_topic" "alerts" {
  name = "${var.name_prefix}-infrastructure-alerts"
  tags = merge(local.common_tags, { Topic = "infrastructure-alerts" })
}

resource "aws_cloudwatch_metric_alarm" "ecs_cpu" {
  for_each            = var.ecs_service_names
  alarm_name          = "${var.name_prefix}-${each.key}-high-cpu"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "CPUUtilization"
  namespace           = "AWS/ECS"
  period              = 300
  statistic           = "Average"
  threshold           = var.ecs_cpu_threshold
  alarm_description   = "ECS service CPU utilization is high"
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    ClusterName = var.ecs_cluster_name
    ServiceName = each.value
  }
  tags = local.common_tags
}

resource "aws_cloudwatch_metric_alarm" "ecs_memory" {
  for_each            = var.ecs_service_names
  alarm_name          = "${var.name_prefix}-${each.key}-high-memory"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "MemoryUtilization"
  namespace           = "AWS/ECS"
  period              = 300
  statistic           = "Average"
  threshold           = var.ecs_memory_threshold
  alarm_description   = "ECS service memory utilization is high"
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    ClusterName = var.ecs_cluster_name
    ServiceName = each.value
  }
  tags = local.common_tags
}

resource "aws_cloudwatch_metric_alarm" "document_queue" {
  alarm_name          = "${var.name_prefix}-document-queue-backlog"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "ApproximateNumberOfMessagesVisible"
  namespace           = "AWS/SQS"
  period              = 300
  statistic           = "Sum"
  threshold           = var.queue_backlog_threshold
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    QueueName = var.document_processing_queue_name
  }
  tags = local.common_tags
}

resource "aws_cloudwatch_metric_alarm" "dlq" {
  for_each            = var.dlq_queue_names
  alarm_name          = "${var.name_prefix}-${each.key}-dlq-messages"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 1
  metric_name         = "ApproximateNumberOfMessagesVisible"
  namespace           = "AWS/SQS"
  period              = 300
  statistic           = "Sum"
  threshold           = 0
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    QueueName = each.value
  }
  tags = local.common_tags
}

resource "aws_cloudwatch_metric_alarm" "rds_storage" {
  alarm_name          = "${var.name_prefix}-rds-low-storage"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 1
  metric_name         = "FreeStorageSpace"
  namespace           = "AWS/RDS"
  period              = 300
  statistic           = "Average"
  threshold           = var.rds_free_storage_threshold_bytes
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    DBInstanceIdentifier = var.rds_identifier
  }
  tags = local.common_tags
}

resource "aws_cloudwatch_metric_alarm" "alb_unhealthy" {
  alarm_name          = "${var.name_prefix}-alb-unhealthy-targets"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "UnHealthyHostCount"
  namespace           = "AWS/ApplicationELB"
  period              = 300
  statistic           = "Maximum"
  threshold           = 0
  alarm_actions       = [aws_sns_topic.alerts.arn]
  dimensions = {
    LoadBalancer = var.alb_arn_suffix
  }
  tags = local.common_tags
}
